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
import com.google.devtools.ksp.symbol.KSFunctionDeclaration
import com.google.devtools.ksp.symbol.KSPropertyDeclaration
import com.google.devtools.ksp.symbol.Modifier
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

        val declarationsByName = optIns.associate { optIn -> optIn.declaration.qualifiedName?.asString() to optIn.declaration }
        models.forEach { model ->
            val declaration = declarationsByName[model.qualifiedName] ?: return@forEach
            // Re-typed inherited members, so `allFunctions()` reports `User` where the supertype wrote
            // `T`. Computed for every reflected class, not just proxied interfaces.
            model.inheritedFunctions = inheritedFunctions(declaration, model, reflectedNames, converter)
            model.inheritedProperties = inheritedProperties(declaration, model, reflectedNames, converter)
            model.sealedSubclassNames = sealedSubclasses(declaration, optIns.map { it.declaration })
            if (!model.isInterface) return@forEach
            // `null` means "no proxy"; the reason is already in the build log.
            val functions = planProxy(declaration, model, converter) ?: return@forEach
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
                // Reflectivity is a static property of the declaration, so a companion object carrying
                // the marker counts for its class — that is the form that reads naturally when the
                // class itself has nothing to implement.
                val companionImplementsMarker = markerType != null &&
                    declaration.declarations
                        .filterIsInstance<KSClassDeclaration>()
                        .firstOrNull { it.isCompanionObject }
                        ?.let { companion -> markerType.isAssignableFrom(companion.asStarProjectedType()) } == true
                when {
                    // A class's own `@KmpReflect` writes the option; the marker that brought it in is
                    // the fallback, and only then the annotation's default.
                    marker != null -> add(declaration, declaredIncludeNonPublic(declaration) ?: marker.includeNonPublic)
                    implementsMarker || companionImplementsMarker -> add(declaration, null)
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
     * Every member is re-typed through `asMemberOf`, so an interface that extends `Crud<User>` yields
     * `find(): User` rather than the supertype's `find(): T` — the proxy's override then matches what
     * `KmpClass.allFunctions` reports. The replacement also decides the one remaining refusal: when it
     * leaves a type parameter behind (`Repo<T> : Crud<T>` reflected as `Repo<*>`), the override would
     * have no concrete type to cast to.
     *
     * `suspend` members are fine: the override keeps the modifier and the handler answers through its
     * own suspend entry point.
     */
    private fun planProxy(
        declaration: KSClassDeclaration,
        model: ClassModel,
        converter: SymbolConverter,
    ): List<FunctionModel>? {
        // Own members first, then each ancestor's own: `getAllFunctions()` cannot be used here because
        // it stops at a generic supertype (see `ancestorsOf`).
        val abstractFunctions = declaration.declaredFunctions().filter { it.isAbstract }
            .map { function -> function to emptyMap<String, TypeModel>() }
            .toList() +
            ancestorsOf(declaration, converter)
                .filter { ancestor -> ancestor.declaration.qualifiedName?.asString() != "kotlin.Any" }
                .flatMap { ancestor ->
                    ancestor.declaration.declaredFunctions()
                        .filter { function -> function.isAbstract }
                        .map { function -> function to ancestor.substitutions }
                }
        if (abstractFunctions.isEmpty()) {
            logger.info("kmp-reflect: '${model.qualifiedName}' has no abstract function; no proxy generated.")
            return null
        }
        // A generic interface cannot be implemented with a projection (`class P : Crud<*>` is illegal),
        // and its members have no concrete return type to cast to. Proxy the sub-interface that supplies
        // the arguments instead.
        if (declaration.typeParameters.isNotEmpty()) {
            logger.warn(
                "kmp-reflect: '${model.qualifiedName}' is generic; no proxy generated. Extend it with " +
                    "concrete type arguments and proxy the sub-interface.",
                declaration,
            )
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
        val unsupported = abstractFunctions.filter { (function, _) ->
            function.extensionReceiver != null || function.typeParameters.isNotEmpty()
        }
        if (unsupported.isNotEmpty()) {
            logger.warn(
                "kmp-reflect: '${model.qualifiedName}' has members a proxy cannot forward " +
                    "(${unsupported.joinToString { (function, _) -> function.simpleName.asString() }}); " +
                    "no proxy generated.",
                declaration,
            )
            return null
        }

        val functions = abstractFunctions.mapNotNull { (function, substitutions) ->
            runCatching { converter.inheritedFunctionModel(function, substitutions) }
                .onFailure { error ->
                    logger.warn("kmp-reflect: could not resolve '${function.simpleName}' for a proxy: ${error.message}")
                }
                .getOrNull()
        }.distinctBy { it.signature }

        if (functions.size != abstractFunctions.size) {
            logger.warn(
                "kmp-reflect: '${model.qualifiedName}' has members whose signature could not be resolved; " +
                    "no proxy generated.",
                declaration,
            )
            return null
        }
        val unresolved = functions.filter { !it.invokable }
        if (unresolved.isNotEmpty()) {
            logger.warn(
                "kmp-reflect: '${model.qualifiedName}' is generic itself, or extends a generic interface " +
                    "whose arguments do not reach a concrete type " +
                    "(${unresolved.joinToString { it.name }}); a proxy cannot forward members that still " +
                    "mention a type parameter. No proxy generated.",
                declaration,
            )
            return null
        }
        return functions
    }

    /**
     * Every ancestor of [declaration], with the type arguments in effect there: `UserApi : Crud<User>`
     * yields `Crud -> {T: User}`.
     *
     * Walked by hand rather than with `getAllFunctions()`: KSP2 does not expand a **generic**
     * supertype's members, so `Crud<T>`'s `find` never appears in `UserApi`'s own `getAllFunctions()` —
     * which is why inherited generic members were invisible before this walker existed. The map is
     * carried downwards, so a parameter written two levels up still resolves at its members; a star
     * projection contributes nothing, and that is what leaves `T` in place for `Repo<*>`.
     */
    private fun ancestorsOf(
        declaration: KSClassDeclaration,
        converter: SymbolConverter,
    ): List<Ancestor> {
        val result = mutableListOf<Ancestor>()
        val visited = mutableSetOf<String>()

        fun walk(current: KSClassDeclaration, inherited: Map<String, TypeModel>) {
            current.superTypes.forEach { reference ->
                val type = reference.resolve()
                val ancestor = type.declaration as? KSClassDeclaration ?: return@forEach
                val name = ancestor.qualifiedName?.asString() ?: return@forEach
                if (!visited.add(name)) return@forEach
                val local = mutableMapOf<String, TypeModel>()
                ancestor.typeParameters.forEachIndexed { index, parameter ->
                    val argument = type.arguments.getOrNull(index)?.type?.resolve()
                    if (argument != null && !argument.isError) {
                        local[parameter.name.asString()] = converter.typeModel(argument).substitute(inherited)
                    }
                }
                val merged = inherited + local
                result += Ancestor(ancestor, merged)
                walk(ancestor, merged)
            }
        }

        walk(declaration, emptyMap())
        return result
    }

    /**
     * Inherited functions re-typed in the context of [declaration].
     *
     * Only members the runtime could not reach any other way are copied, so the common case stays
     * zero-copy: a generic supertype (linked by declaration, where the member still reads `T`) and a
     * supertype from another module (its metadata value is `internal` there, so it cannot be linked)
     * get their own entry here, everything else is described through
     * [ClassModel.reflectedSupertypeNames].
     */
    private fun inheritedFunctions(
        declaration: KSClassDeclaration,
        model: ClassModel,
        reflectedNames: Set<String>,
        converter: SymbolConverter,
    ): List<FunctionModel> {
        val declared = model.functions.map { it.signature }.toSet()
        val copied = mutableListOf<FunctionModel>()
        ancestorsOf(declaration, converter).forEach { ancestor ->
            val owner = ancestor.declaration
            val ownerName = owner.qualifiedName?.asString() ?: return@forEach
            // `Any` is inherited by everything and describes nothing this library can use.
            if (ownerName == "kotlin.Any") return@forEach
            // A linkable supertype is followed at runtime through `reflectedSupertypes`; no copy needed.
            if (owner.typeParameters.isEmpty() && ownerName in reflectedNames) return@forEach
            owner.declaredFunctions()
                .filter { function -> Modifier.PRIVATE !in function.modifiers && Modifier.PROTECTED !in function.modifiers }
                .filter { function -> function.signature() !in declared }
                .mapNotNull { function ->
                    runCatching { converter.inheritedFunctionModel(function, ancestor.substitutions) }
                        .onFailure { error ->
                            logger.warn(
                                "kmp-reflect: could not re-type inherited '${function.simpleName}' of " +
                                    "'${model.qualifiedName}': ${error.message}",
                            )
                        }
                        .getOrNull()
                }
                .forEach(copied::add)
        }
        return copied.distinctBy { it.signature }
    }

    /**
     * Direct subclasses of a `sealed` declaration, found by walking this module's source.
     *
     * KSP has no `sealedSubclasses` API. A hierarchy split across modules cannot be seen either, so
     * this is "what this compilation knows", not a closed set — the reason it is documented as such.
     */
    private fun sealedSubclasses(
        declaration: KSClassDeclaration,
        candidates: List<KSClassDeclaration>,
    ): List<String> {
        if (Modifier.SEALED !in declaration.modifiers) return emptyList()
        return candidates
            .filter { candidate -> candidate.superTypes.any { it.resolve().declaration == declaration } }
            .mapNotNull { candidate -> candidate.qualifiedName?.asString() }
            .distinct()
    }

    /**
     * Inherited properties re-typed in the context of [declaration], mirroring [inheritedFunctions].
     *
     * Same copy rules: a linkable supertype is followed at runtime through `reflectedSupertypes`, a
     * generic or cross-module one gets a local copy with the arguments substituted.
     */
    private fun inheritedProperties(
        declaration: KSClassDeclaration,
        model: ClassModel,
        reflectedNames: Set<String>,
        converter: SymbolConverter,
    ): List<PropertyModel> {
        val declared = model.properties.map { it.name }.toSet()
        val copied = mutableListOf<PropertyModel>()
        ancestorsOf(declaration, converter).forEach { ancestor ->
            val owner = ancestor.declaration
            val ownerName = owner.qualifiedName?.asString() ?: return@forEach
            if (ownerName == "kotlin.Any") return@forEach
            if (owner.typeParameters.isEmpty() && ownerName in reflectedNames) return@forEach
            owner.declarations
                .filterIsInstance<KSPropertyDeclaration>()
                .filter { property -> Modifier.PRIVATE !in property.modifiers && Modifier.PROTECTED !in property.modifiers }
                .filter { property -> property.simpleName.asString() !in declared }
                .mapNotNull { property ->
                    runCatching { converter.inheritedPropertyModel(property, ancestor.substitutions) }
                        .onFailure { error ->
                            logger.warn(
                                "kmp-reflect: could not re-type inherited '${property.simpleName}' of " +
                                    "'${model.qualifiedName}': ${error.message}",
                            )
                        }
                        .getOrNull()
                }
                .forEach(copied::add)
        }
        return copied.distinctBy { it.name }
    }

    /** The functions declared in this class's own body, without the inherited ones. */
    private fun KSClassDeclaration.declaredFunctions(): Sequence<KSFunctionDeclaration> =
        declarations.filterIsInstance<KSFunctionDeclaration>()

    /** Name plus parameter type names, matching what `KmpFunction.signature` reports at runtime. */
    private fun KSFunctionDeclaration.signature(): String =
        simpleName.asString() + "(" +
            parameters.joinToString(", ") { parameter ->
                val type = parameter.type.resolve()
                type.declaration.qualifiedName?.asString() ?: type.declaration.simpleName.asString()
            } + ")"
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

/**
 * An inherited type, together with the type arguments the inheriting class supplies to it.
 *
 * `substitutions` maps that ancestor's type parameters to what they mean here — empty for an ancestor
 * that takes no arguments, `{T: User}` for `Crud<User>`.
 */
private class Ancestor(
    val declaration: KSClassDeclaration,
    val substitutions: Map<String, TypeModel>,
)

/** Every class declaration nested somewhere under these declarations. */
private fun Sequence<KSDeclaration>.allClasses(): Sequence<KSClassDeclaration> = flatMap { declaration ->
    if (declaration is KSClassDeclaration) {
        sequenceOf(declaration) + declaration.declarations.allClasses()
    } else {
        emptySequence()
    }
}
