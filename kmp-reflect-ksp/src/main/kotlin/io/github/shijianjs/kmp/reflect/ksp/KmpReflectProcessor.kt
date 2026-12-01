package io.github.shijianjs.kmp.reflect.ksp

import com.google.devtools.ksp.processing.CodeGenerator
import com.google.devtools.ksp.processing.Dependencies
import com.google.devtools.ksp.processing.KSPLogger
import com.google.devtools.ksp.processing.Resolver
import com.google.devtools.ksp.processing.SymbolProcessor
import com.google.devtools.ksp.processing.SymbolProcessorEnvironment
import com.google.devtools.ksp.symbol.ClassKind
import com.google.devtools.ksp.symbol.KSAnnotated
import com.google.devtools.ksp.symbol.KSAnnotation
import com.google.devtools.ksp.symbol.KSClassDeclaration
import com.google.devtools.ksp.symbol.KSDeclaration
import com.google.devtools.ksp.symbol.KSFile
import com.google.devtools.ksp.symbol.KSTypeParameter
import com.squareup.kotlinpoet.FileSpec
import java.io.OutputStreamWriter
import java.nio.charset.StandardCharsets

/**
 * The processor: finds the opt-in declarations, converts them once, and writes plain Kotlin.
 *
 * Work happens in the first round only. Generated files are ordinary source, not new symbols to
 * process, so later rounds have nothing to do; the flag also keeps a second invocation from writing
 * the same files twice.
 */
internal class KmpReflectProcessor(private val environment: SymbolProcessorEnvironment) : SymbolProcessor {
    private val logger: KSPLogger = environment.logger
    private val codeGenerator: CodeGenerator = environment.codeGenerator
    private val options: Options = Options.parse(environment.options, logger)

    private var processed: Boolean = false

    override fun process(resolver: Resolver): List<KSAnnotated> {
        if (processed) return emptyList()
        processed = true

        val optIns = collectDeclarations(resolver)
        if (optIns.isEmpty()) {
            logger.info(
                "kmp-reflect: no @${KmpNames.KMP_REFLECT}, no @${KmpNames.KMP_REFLECT}-carrying annotation " +
                    "and no ${KmpNames.KMP_REFLECTABLE} declarations in this module.",
            )
            return emptyList()
        }

        val ignored = resolver.getSymbolsWithAnnotation(KmpNames.KMP_REFLECT_IGNORE)
            .mapNotNull { (it as? KSDeclaration)?.qualifiedName?.asString() }
            .toSet()
        val converter = SymbolConverter(logger, options.publicOnly, ignored)
        val reflectedNames = optIns.mapNotNull { optIn -> optIn.declaration.qualifiedName?.asString() }.toSet()

        val models = optIns.mapNotNull { optIn ->
            val declaration = optIn.declaration
            runCatching {
                converter.classModel(declaration, reflectedNames, optIn.includeNonPublic ?: true)
            }.onFailure { error ->
                logger.error(
                    "kmp-reflect could not reflect '${declaration.qualifiedName?.asString()}': ${error.message}",
                    declaration,
                )
            }.getOrNull()
        }
        if (models.isEmpty()) return emptyList()

        val modelsByName = models.associateBy { it.qualifiedName }
        models.forEach { model ->
            if (!model.isInterface) return@forEach
            val declaration = optIns.firstOrNull { optIn ->
                optIn.declaration.qualifiedName?.asString() == model.qualifiedName
            }?.declaration ?: return@forEach
            // `null` means "no proxy"; the reason is already in the build log.
            val functions = planProxy(declaration, model, modelsByName) ?: return@forEach
            model.proxyable = true
            model.proxyFunctions = functions
        }

        writeMetadata(models, optIns.map { optIn -> optIn.declaration })
        writeProxies(models)
        writeRegistry(models, resolver)

        logger.info(
            "kmp-reflect: reflected ${models.size} class(es) " +
                "(${models.count { it.proxyable }} prox${if (models.count { it.proxyable } == 1) "y" else "ies"}).",
        )
        return emptyList()
    }

    private fun writeMetadata(models: List<ClassModel>, declarations: List<KSClassDeclaration>) {
        val writer = MetadataWriter()
        models.forEach { model ->
            val origin = declarations.firstOrNull { it.qualifiedName?.asString() == model.qualifiedName }?.containingFile
            write(writer.file(model), origin, aggregating = false)
        }
    }

    private fun writeProxies(models: List<ClassModel>) {
        val writer = ProxyWriter(MetadataWriter())
        models.filter { it.proxyable }.forEach { model ->
            write(writer.file(model), origin = null, aggregating = false)
        }
    }

    private fun writeRegistry(models: List<ClassModel>, resolver: Resolver) {
        val target = options.registry
        if (target == null) {
            if (options.resourceDirs.isNotEmpty()) {
                logger.warn(
                    "kmp-reflect: resource directories are configured, but 'kmp.reflect.registry' is not. " +
                        "Resources are only inlined into the generated module object; nothing was generated.",
                )
            }
            return
        }
        val resources = if (options.resourceDirs.isEmpty()) {
            emptyList()
        } else {
            ResourceScanner(logger).scan(options.resourceDirs)
        }
        val file = RegistryWriter().file(target, options.moduleName, models, resources)
        write(file, origin = null, aggregating = true, allFiles = resolver.getAllFiles().toList())
        logger.info(
            "kmp-reflect: wrote module object '${target.packageName}.${target.objectName}' " +
                "with ${models.size} class(es) and ${resources.size} resource(s).",
        )
    }

    private fun write(
        spec: FileSpec,
        origin: KSFile?,
        aggregating: Boolean,
        allFiles: List<KSFile> = emptyList(),
    ) {
        val dependencies = when {
            aggregating -> Dependencies(aggregating = true, *(allFiles.toTypedArray()))
            origin != null -> Dependencies(aggregating = false, origin)
            else -> Dependencies(aggregating = false)
        }
        val stream = codeGenerator.createNewFile(dependencies, spec.packageName, spec.name)
        OutputStreamWriter(stream, StandardCharsets.UTF_8).use { writer -> spec.writeTo(writer) }
    }

    /**
     * Collects the opt-in declarations: classes whose annotations lead back to `@KmpReflect`,
     * implementors of the marker interface, and the companion objects of those classes.
     *
     * The walk starts at the **declarations**, not at the annotation name: KSP only answers
     * `getSymbolsWithAnnotation` for symbols in the current compilation, so a marker annotation
     * shipped by a library (`@KmpReflect` sitting on `@Api` in a dependency) would never be found by
     * searching for it. Reading each source class's annotations and following the annotation's own
     * declarations covers both — local markers and ones from a jar.
     *
     * Each entry carries the `includeNonPublic` its marker chain decided, so a class pulled in by a
     * business annotation inherits the setting instead of silently falling back to the default.
     */
    private fun collectDeclarations(resolver: Resolver): List<OptIn> {
        val found = LinkedHashMap<String, OptIn>()
        val markers = mutableMapOf<String, Marker?>()
        val markerInterface = resolver.getClassDeclarationByName(resolver.getKSNameFromString(KmpNames.KMP_REFLECTABLE))
        if (markerInterface == null) {
            logger.warn("kmp-reflect: '${KmpNames.KMP_REFLECTABLE}' is not on the compile classpath.")
        }
        val markerType = markerInterface?.asStarProjectedType()

        fun add(declaration: KSClassDeclaration, includeNonPublic: Boolean?) {
            val name = declaration.qualifiedName?.asString() ?: return
            found.putIfAbsent(name, OptIn(declaration, includeNonPublic))
            declaration.declarations
                .filterIsInstance<KSClassDeclaration>()
                .firstOrNull { it.isCompanionObject }
                ?.let { companion ->
                    companion.qualifiedName?.asString()?.let { found.putIfAbsent(it, OptIn(companion, includeNonPublic)) }
                }
        }

        resolver.getAllFiles()
            .flatMap { it.declarations.allClasses() }
            .filter { declaration -> declaration.qualifiedName?.asString() != KmpNames.KMP_REFLECTABLE }
            // A marker annotation is a name to look for, not something to describe: reflecting it
            // would put metadata about the marker into the registry nobody asked for.
            .filter { declaration -> declaration.classKind != ClassKind.ANNOTATION_CLASS }
            .forEach { declaration ->
                val marker = declaration.annotations.firstNotNullOfOrNull { annotation ->
                    markerOf(annotation, markers, mutableSetOf())
                }
                val implementsMarker = markerType != null && markerType.isAssignableFrom(declaration.asStarProjectedType())
                when {
                    // A class's own `@KmpReflect` writes the option; the marker that brought it in is
                    // the fallback, and only then the annotation's default.
                    marker != null -> add(declaration, declaredIncludeNonPublic(declaration) ?: marker.includeNonPublic)
                    implementsMarker -> add(declaration, null)
                }
            }

        return found.values.toList()
    }

    /**
     * Whether [annotation] is an opt-in marker, following `@KmpReflect` through annotation-on-annotation
     * chains the way Spring resolves `@Component` on `@Service`.
     *
     * Returns `null` when the chain never reaches `@KmpReflect`, so an ordinary business annotation
     * (`@GET`, `@Serializable`) costs one resolved declaration and nothing more. [visiting] stops a
     * cycle (`@A` on `@B`, `@B` on `@A`); [cache] keeps a chain shared by many classes from being
     * resolved once per class.
     */
    private fun markerOf(
        annotation: KSAnnotation,
        cache: MutableMap<String, Marker?>,
        visiting: MutableSet<String>,
    ): Marker? {
        val declaration = annotation.annotationType.resolve().declaration
        val name = declaration.qualifiedName?.asString() ?: return null
        if (name == KmpNames.KMP_REFLECT) {
            return Marker((declaration as? KSClassDeclaration)?.let(::declaredIncludeNonPublic))
        }
        if (cache.containsKey(name)) return cache[name]
        if (!visiting.add(name)) return null
        val found = (declaration as? KSClassDeclaration)
            ?.annotations
            ?.firstNotNullOfOrNull { meta -> markerOf(meta, cache, visiting) }
        visiting.remove(name)
        cache[name] = found
        return found
    }

    /**
     * The `includeNonPublic` written on [declaration]'s own `@KmpReflect`, or `null` when it has none.
     *
     * `null` is not "false": it means the declaration has nothing of its own to say, so the value
     * inherited from the marker that brought it in applies, and only then the annotation's default.
     */
    private fun declaredIncludeNonPublic(declaration: KSClassDeclaration): Boolean? =
        declaration.annotations
            .firstOrNull { it.shortName.asString() == "KmpReflect" }
            ?.arguments
            ?.firstOrNull { it.name?.asString() == "includeNonPublic" }
            ?.value as? Boolean

    /**
     * The members a generated proxy for [declaration] would override, or `null` when none can be
     * generated.
     *
     * The list covers this interface's own abstract functions **and** the ones inherited from
     * supertypes reflected in the same module — which is why the lookup goes through [modelsByName]
     * instead of [model]: the inherited member's metadata lives in the supertype's model, and
     * `KmpClass.allFunctions` is what finds it again at runtime. A supertype from another module is
     * refused, because its metadata value is `internal` there and the proxy would have no
     * `KmpFunction` to hand the handler.
     *
     * `suspend` members are fine: the override keeps the modifier and the handler answers through its
     * own suspend entry point.
     */
    private fun planProxy(
        declaration: KSClassDeclaration,
        model: ClassModel,
        modelsByName: Map<String, ClassModel>,
    ): List<FunctionModel>? {
        val abstractFunctions = declaration.getAllFunctions().filter { it.isAbstract }.toList()
        if (abstractFunctions.isEmpty()) {
            logger.info("kmp-reflect: '${model.qualifiedName}' has no abstract function; no proxy generated.")
            return null
        }
        // KSP has no `isAbstract` on properties; comparing counts is cheaper and safer: any property
        // the metadata does not describe is either inherited or abstract, and both block a proxy.
        if (declaration.getAllProperties().toList().isNotEmpty()) {
            logger.warn(
                "kmp-reflect: '${model.qualifiedName}' declares properties, which proxies do not " +
                    "support in v0.1; no proxy generated.",
                declaration,
            )
            return null
        }
        val unreachableSupertype = abstractFunctions
            .filter { function -> function.parentDeclaration?.qualifiedName?.asString() != model.qualifiedName }
            .filter { function -> function.parentDeclaration?.qualifiedName?.asString()?.let(modelsByName::get) == null }
            .map { function -> function.parentDeclaration?.qualifiedName?.asString() }
            .distinct()
        if (unreachableSupertype.isNotEmpty()) {
            logger.warn(
                "kmp-reflect: '${model.qualifiedName}' inherits abstract members from " +
                    "(${unreachableSupertype.joinToString()}), which ${if (unreachableSupertype.size == 1) "is" else "are"} " +
                    "not reflected in this module; no proxy generated. Reflect the supertype here, or " +
                    "declare the members on this interface.",
                declaration,
            )
            return null
        }
        val genericSupertype = (abstractFunctions.map { it.parentDeclaration } + declaration)
            .mapNotNull { it?.qualifiedName?.asString() }
            .distinct()
            .mapNotNull(modelsByName::get)
            .filter { it.typeParameters.isNotEmpty() }
        if (genericSupertype.isNotEmpty()) {
            logger.warn(
                "kmp-reflect: '${model.qualifiedName}' is generic itself or extends a generic interface " +
                    "(${genericSupertype.joinToString { it.qualifiedName }}); a proxy cannot forward " +
                    "members whose types are not substituted. No proxy generated.",
                declaration,
            )
            return null
        }
        val unsupported = abstractFunctions.filter { function ->
            function.extensionReceiver != null ||
                function.typeParameters.isNotEmpty() ||
                function.parameters.any { it.type.resolve().declaration is KSTypeParameter } ||
                function.returnType?.resolve()?.declaration is KSTypeParameter
        }
        if (unsupported.isNotEmpty()) {
            logger.warn(
                "kmp-reflect: '${model.qualifiedName}' has members a proxy cannot forward " +
                    "(${unsupported.joinToString { it.simpleName.asString() }}); no proxy generated.",
                declaration,
            )
            return null
        }

        val functions = abstractFunctions.mapNotNull { function ->
            val owner = function.parentDeclaration?.qualifiedName?.asString()
            val ownerModel = if (owner == model.qualifiedName) model else owner?.let(modelsByName::get)
            ownerModel?.functions?.firstOrNull { candidate ->
                candidate.name == function.simpleName.asString() &&
                    candidate.parameters.size == function.parameters.size &&
                    candidate.invokable
            }
        }.distinctBy { it.signature }.toList()

        if (functions.size != abstractFunctions.size) {
            logger.warn(
                "kmp-reflect: '${model.qualifiedName}' has members without generated metadata; no proxy generated.",
                declaration,
            )
            return null
        }
        return functions
    }
}

/**
 * A declaration to reflect, together with the `includeNonPublic` its marker chain resolved.
 *
 * `null` means nothing on the chain wrote the option, so the annotation's default applies.
 */
private class OptIn(val declaration: KSClassDeclaration, val includeNonPublic: Boolean?)

/**
 * A marker annotation, carrying the `includeNonPublic` written on the `@KmpReflect` at the end of its
 * chain (`null` when nobody wrote it, which means the annotation's default applies).
 */
private class Marker(val includeNonPublic: Boolean?)

/** Every class declaration nested somewhere under these declarations. */
private fun Sequence<KSDeclaration>.allClasses(): Sequence<KSClassDeclaration> = flatMap { declaration ->
    if (declaration is KSClassDeclaration) {
        sequenceOf(declaration) + declaration.declarations.allClasses()
    } else {
        emptySequence()
    }
}
