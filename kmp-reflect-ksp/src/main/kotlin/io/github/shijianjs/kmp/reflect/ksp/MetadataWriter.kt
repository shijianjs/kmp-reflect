package io.github.shijianjs.kmp.reflect.ksp

import com.squareup.kotlinpoet.ANY
import com.squareup.kotlinpoet.AnnotationSpec
import com.squareup.kotlinpoet.ClassName
import com.squareup.kotlinpoet.CodeBlock
import com.squareup.kotlinpoet.FileSpec
import com.squareup.kotlinpoet.FunSpec
import com.squareup.kotlinpoet.KModifier

import com.squareup.kotlinpoet.ParameterizedTypeName.Companion.parameterizedBy
import com.squareup.kotlinpoet.PropertySpec
import com.squareup.kotlinpoet.TypeName

/**
 * Writes the generated Kotlin for reflected metadata: one `internal` top-level value per class,
 * a `lazy` initialiser, and every member's invocation inlined as a lambda.
 *
 * The writer is stateful only for the currently written class, which the member writers need as the
 * receiver type of their `as` casts. It is used from a single thread by the processor.
 */
internal class MetadataWriter {
    private var owner: ClassModel? = null

    private fun constructorBridgeName(model: ClassModel, index: Int): String =
        "kmpCall_${model.valueName}_constructor$index"

    private fun functionBridgeName(model: ClassModel, index: Int): String =
        "kmpCall_${model.valueName}_function$index"

    /** The file carrying [model]'s metadata, written into [ClassModel.packageName]. */
    fun file(model: ClassModel): FileSpec {
        owner = model
        try {
            val builder = FileSpec.builder(model.packageName, metadataFileName(model.qualifiedName))
                .addAnnotation(fileSuppress())
            addVarargBridges(builder, model)
            builder.addProperty(
                PropertySpec.builder(model.valueName, KmpNames.KMP_CLASS)
                    .addModifiers(KModifier.INTERNAL)
                    .delegate(
                        CodeBlock.builder()
                            .add("lazy {\n")
                            .indent()
                            .add(classBlock(model))
                            .add("\n")
                            .unindent()
                            .add("}")
                            .build(),
                    )
                    .build(),
            )

            model.companionQualifiedName?.let { companion ->
                builder.addProperty(companionAccessor(model, companion))
            }
            return builder.build()
        } finally {
            owner = null
        }
    }

    /**
     * `val Person.Companion.kmpClass: KmpClass` — the metadata with no registry lookup at all.
     *
     * `Person.kmpClass` resolves to it, which is as close to a static accessor as Kotlin offers.
     * Generated only for a class that declares a companion object: a class without one gives no
     * expression to hang the property on.
     */
    private fun companionAccessor(model: ClassModel, companion: String): PropertySpec =
        PropertySpec.builder("kmpClass", KmpNames.KMP_CLASS)
            .receiver(ClassName.bestGuess(companion))
            .getter(FunSpec.getterBuilder().addStatement("return %N", model.valueName).build())
            .build()

    /**
     * Writes one file-private bridge per invokable member that takes a `vararg` parameter.
     *
     * The spread has to sit in a normal function body over a plain parameter, not in the invoker
     * lambda: the Kotlin/Wasm backend fails its own lowering when a spread is applied to a cast
     * expression inside a function value ("Argument CLASS Any must be an array"), which breaks the
     * whole test executable. The bridge therefore receives the array already cast, and the invoker
     * only passes it through.
     */
    private fun addVarargBridges(builder: FileSpec.Builder, model: ClassModel) {
        model.constructors.forEachIndexed { index, constructor ->
            if (!constructor.invokable || constructor.parameters.none { it.isVararg }) return@forEachIndexed
            builder.addFunction(
                bridge(
                    name = constructorBridgeName(model, index),
                    receiverType = null,
                    parameters = constructor.parameters,
                    suspend = false,
                ) { CodeBlock.of("%T(%L)", ownerType(), bridgeArguments(constructor.parameters)) },
            )
        }
        model.functions.forEachIndexed { index, function ->
            if (!function.invokable || function.parameters.none { it.isVararg }) return@forEachIndexed
            builder.addFunction(
                bridge(
                    name = functionBridgeName(model, index),
                    receiverType = ownerType(),
                    parameters = function.parameters,
                    suspend = function.isSuspend,
                ) {
                    CodeBlock.of("target.%N(%L)", function.name, bridgeArguments(function.parameters))
                },
            )
        }
    }

    private fun bridge(
        name: String,
        receiverType: TypeName?,
        parameters: List<ParameterModel>,
        suspend: Boolean,
        call: () -> CodeBlock,
    ): FunSpec {
        val builder = FunSpec.builder(name)
            .addModifiers(KModifier.PRIVATE)
        if (suspend) builder.addModifiers(KModifier.SUSPEND)
        if (receiverType != null) builder.addParameter("target", receiverType)
        parameters.forEachIndexed { index, parameter ->
            val element = parameter.type.castTypeName() ?: ANY.copy(nullable = true)
            builder.addParameter("arg$index", if (parameter.isVararg) arrayType(element) else element)
        }
        return builder
            .returns(ANY.copy(nullable = true))
            .addCode("return %L\n", call())
            .build()
    }

    /** The bridge call's arguments: one named parameter per member parameter, spread where vararg. */
    private fun bridgeArguments(parameters: List<ParameterModel>): CodeBlock = CodeBlock.builder().apply {
        parameters.forEachIndexed { index, parameter ->
            if (index > 0) add(", ")
            if (parameter.isVararg) add("*arg$index") else add("arg$index")
        }
    }.build()

    /** The invoker's arguments for a bridge: each one cast back to its declared type, no spread. */
    private fun castArguments(parameters: List<ParameterModel>): CodeBlock = CodeBlock.builder().apply {
        parameters.forEachIndexed { index, parameter ->
            if (index > 0) add(", ")
            val castType = parameter.type.castTypeName() ?: ANY.copy(nullable = true)
            add("args[%L] as %T", parameter.index, if (parameter.isVararg) arrayType(castType) else castType)
        }
    }.build()

    /** An `@file:Suppress` that keeps the generated casts and unused holder quiet. */
    fun fileSuppress(): AnnotationSpec = AnnotationSpec.builder(KmpNames.SUPPRESS)
        .addMember(
            "%S, %S, %S, %S",
            "UNCHECKED_CAST",
            "unused",
            "RedundantVisibilityModifier",
            "RemoveExplicitTypeArguments",
        )
        .build()

    private fun classBlock(model: ClassModel): CodeBlock = CodeBlock.builder().apply {
        add("%T(\n", KmpNames.KMP_CLASS)
        indent()
        add("qualifiedName = %S,\n", model.qualifiedName)
        add("simpleName = %S,\n", model.simpleName)
        // Every one of these has a default on `KmpClass`; writing them unconditionally is a large part
        // of why the generated files are several times the size of the classes they describe.
        if (model.packageName != model.qualifiedName.substringBeforeLast('.', "")) {
            add("packageName = %S,\n", model.packageName)
        }
        if (model.kind != "CLASS") {
            add("kind = %T.%L,\n", KmpNames.KMP_KIND, model.kind)
        }
        if (model.visibility != "PUBLIC") {
            add("visibility = %T.%L,\n", KmpNames.KMP_VISIBILITY, model.visibility)
        }
        if (model.modifiers.isNotEmpty()) add("modifiers = ").modifierSet(model.modifiers).add(",\n")
        if (model.annotations.isNotEmpty()) add("annotations = ").annotationList(model.annotations).add(",\n")
        if (model.typeParameters.isNotEmpty()) add("typeParameters = ").typeParameterList(model.typeParameters).add(",\n")
        if (model.supertypes.isNotEmpty()) add("supertypes = ").typeList(model.supertypes).add(",\n")
        if (model.reflectedSupertypeNames.isNotEmpty()) {
            add("reflectedSupertypes = ").linkedClassList(model.reflectedSupertypeNames).add(",\n")
        }
        if (model.constructors.isNotEmpty()) add("constructors = ").constructorList(model.constructors).add(",\n")
        if (model.functions.isNotEmpty()) add("functions = ").functionList(model.functions).add(",\n")
        if (model.inheritedFunctions.isNotEmpty()) {
            add("inheritedFunctions = ").functionList(model.inheritedFunctions).add(",\n")
        }
        if (model.properties.isNotEmpty()) add("properties = ").propertyList(model.properties).add(",\n")
        if (model.inheritedProperties.isNotEmpty()) {
            add("inheritedProperties = ").propertyList(model.inheritedProperties).add(",\n")
        }
        if (model.enumEntries.isNotEmpty()) add("enumEntries = ").enumEntryList(model).add(",\n")
        if (model.sealedSubclassNames.isNotEmpty()) {
            add("sealedSubclassNames = listOf(")
            model.sealedSubclassNames.forEachIndexed { index, name ->
                if (index > 0) add(", ")
                add("%S", name)
            }
            add("),\n")
        }
        model.companionQualifiedName?.let { add("companion = %L,\n", metadataValueName(it)) }
        if (model.nestedQualifiedNames.isNotEmpty()) {
            add("nestedClasses = ").nestedList(model.nestedQualifiedNames).add(",\n")
        }
        if (model.hasObjectInstance) {
            add("objectInstance = %T,\n", model.className)
        }
        add("runtime = %T::class,\n", model.className)
        if (model.proxyable) {
            add(
                "proxyFactory = { handler -> %L(handler = handler, kmpClass = %L) },\n",
                proxyClassName(model.qualifiedName),
                model.valueName,
            )
        }
        unindent()
        add(")")
    }.build()

    private fun CodeBlock.Builder.modifierSet(modifiers: List<String>): CodeBlock.Builder = apply {
        if (modifiers.isEmpty()) {
            add("emptySet()")
        } else {
            add("setOf(")
            modifiers.forEachIndexed { index, modifier ->
                if (index > 0) add(", ")
                add("%T.%L", KmpNames.KMP_MODIFIER, modifier)
            }
            add(")")
        }
    }

    private fun CodeBlock.Builder.annotationList(annotations: List<AnnotationModel>): CodeBlock.Builder = apply {
        if (annotations.isEmpty()) {
            add("emptyList()")
        } else {
            add("listOf(\n")
            indent()
            annotations.forEach { annotation ->
                annotationBlock(annotation)
                add(",\n")
            }
            unindent()
            add(")")
        }
    }

    private fun CodeBlock.Builder.annotationBlock(annotation: AnnotationModel): CodeBlock.Builder = apply {
        add("%T(type = ", KmpNames.KMP_ANNOTATION)
        typeRef(annotation.type)
        annotation.useSiteTarget?.let { target -> add(", useSiteTarget = %S", target) }
        if (annotation.arguments.isNotEmpty()) {
            add(", arguments = mapOf(")
            annotation.arguments.forEachIndexed { index, (name, argument) ->
                if (index > 0) add(", ")
                add("%S to ", name)
                annotationArgument(argument)
            }
            add(")")
        }
        add(")")
    }

    private fun CodeBlock.Builder.annotationArgument(argument: AnnotationArgument): CodeBlock.Builder = apply {
        when (argument) {
            is AnnotationArgument.Text -> add("%S", argument.value)
            is AnnotationArgument.Number -> add("%L", argument.literal)
            is AnnotationArgument.Flag -> add("%L", argument.value)
            is AnnotationArgument.Character -> add("%S", argument.value.toString())
            is AnnotationArgument.ClassReference -> add("%T::class", argument.className)
            is AnnotationArgument.EnumReference -> add("%T.%N", argument.enumClassName, argument.entryName)
            is AnnotationArgument.Nested -> annotationBlock(argument.annotation)
            is AnnotationArgument.ArrayOf -> {
                if (argument.values.isEmpty()) {
                    // An untyped `listOf()` would leave the map's value type to inference.
                    add("emptyList<Any?>()")
                } else {
                    add("listOf(")
                    argument.values.forEachIndexed { index, value ->
                        if (index > 0) add(", ")
                        annotationArgument(value)
                    }
                    add(")")
                }
            }
            is AnnotationArgument.Unsupported -> add("null")
        }
    }

    private fun CodeBlock.Builder.typeParameterList(parameters: List<TypeParameterModel>): CodeBlock.Builder = apply {
        if (parameters.isEmpty()) {
            add("emptyList()")
        } else {
            add("listOf(\n")
            indent()
            parameters.forEach { parameter ->
                add("%T(name = %S, bounds = ", KmpNames.KMP_TYPE_PARAMETER, parameter.name)
                typeList(parameter.bounds)
                if (parameter.reified) add(", reified = true")
                add("),\n")
            }
            unindent()
            add(")")
        }
    }

    private fun CodeBlock.Builder.typeList(types: List<TypeModel>): CodeBlock.Builder = apply {
        if (types.isEmpty()) {
            add("emptyList()")
        } else {
            add("listOf(\n")
            indent()
            types.forEach { type ->
                typeRef(type)
                add(",\n")
            }
            unindent()
            add(")")
        }
    }

    private fun CodeBlock.Builder.typeRef(type: TypeModel): CodeBlock.Builder = apply {
        // One line, positional first argument, and nothing that the constructor already defaults to:
        // a type reference is the most repeated construct in the generated code (one per parameter,
        // return type and generic argument), and this is what keeps the output proportional to the
        // declarations rather than to the boilerplate describing them.
        add("%T(%S", KmpNames.KMP_TYPE_REF, type.qualifiedName)
        if (type.simpleName != type.qualifiedName.substringAfterLast('.')) {
            add(", simpleName = %S", type.simpleName)
        }
        if (type.kind != "CLASS") {
            add(", kind = %T.%L", KmpNames.KMP_TYPE_KIND, type.kind)
        }
        if (type.nullable) add(", nullable = true")
        if (type.variance != "INVARIANT") {
            add(", variance = %T.%L", KmpNames.KMP_VARIANCE, type.variance)
        }
        if (type.arguments.isNotEmpty()) {
            add(", arguments = ")
            typeList(type.arguments)
        }
        type.className?.let { add(", runtime = %T::class", it) }
        add(")")
    }

    private fun CodeBlock.Builder.constructorList(constructors: List<ConstructorModel>): CodeBlock.Builder = apply {
        if (constructors.isEmpty()) {
            add("emptyList()")
        } else {
            add("listOf(\n")
            indent()
            constructors.forEachIndexed { index, constructor ->
                add("%T(\n", KmpNames.KMP_CONSTRUCTOR)
                indent()
                add("parameters = ").parameterList(constructor.parameters).add(",\n")
                if (constructor.modifiers.isNotEmpty()) add("modifiers = ").modifierSet(constructor.modifiers).add(",\n")
                if (constructor.annotations.isNotEmpty()) {
                    add("annotations = ").annotationList(constructor.annotations).add(",\n")
                }
                if (constructor.visibility != "PUBLIC") {
                    add("visibility = %T.%L,\n", KmpNames.KMP_VISIBILITY, constructor.visibility)
                }
                if (!constructor.invokable) add("isInvokable = false,\n")
                if (constructor.invokable) {
                    if (constructor.parameters.any { it.isVararg }) {
                        // The spread lives in the bridge; see [addVarargBridges].
                        add(
                            "invoker = { args -> %N(%L) },\n",
                            constructorBridgeName(requireNotNull(owner), index),
                            castArguments(constructor.parameters),
                        )
                    } else {
                        add("invoker = { args -> ")
                        argumentDispatch(constructor.parameters) { count ->
                            add("%T(%L)", ownerType(), callArguments(constructor.parameters, count))
                        }
                        add(" },\n")
                    }
                }
                unindent()
                add("),\n")
            }
            unindent()
            add(")")
        }
    }

    private fun CodeBlock.Builder.functionList(functions: List<FunctionModel>): CodeBlock.Builder = apply {
        if (functions.isEmpty()) {
            add("emptyList()")
        } else {
            add("listOf(\n")
            indent()
            functions.forEachIndexed { index, function ->
                add("%T(\n", KmpNames.KMP_FUNCTION)
                indent()
                add("name = %S,\n", function.name)
                add("returnType = ").typeRef(function.returnType).add(",\n")
                if (function.parameters.isNotEmpty()) add("parameters = ").parameterList(function.parameters).add(",\n")
                if (function.typeParameters.isNotEmpty()) {
                    add("typeParameters = ").typeParameterList(function.typeParameters).add(",\n")
                }
                if (function.modifiers.isNotEmpty()) add("modifiers = ").modifierSet(function.modifiers).add(",\n")
                if (function.annotations.isNotEmpty()) add("annotations = ").annotationList(function.annotations).add(",\n")
                if (function.visibility != "PUBLIC") {
                    add("visibility = %T.%L,\n", KmpNames.KMP_VISIBILITY, function.visibility)
                }
                // `isInvokable` defaults to `true`; only the exception is worth a line.
                if (!function.invokable) add("isInvokable = false,\n")
                function.extensionReceiver?.let { receiver ->
                    add("extensionReceiver = ").typeRef(receiver).add(",\n")
                }
                val vararg = function.parameters.any { it.isVararg }
                when {
                    // A `suspend` function's lambda carries the `suspend` modifier itself, so the
                    // runtime can call it from a coroutine and nowhere else.
                    function.isSuspend && function.invokable -> {
                        if (vararg) {
                            add(
                                "suspendInvoker = suspend { receiver, args -> %N(receiver as %T, %L) },\n",
                                functionBridgeName(requireNotNull(owner), index),
                                ownerType(),
                                castArguments(function.parameters),
                            )
                        } else {
                            add("suspendInvoker = suspend { receiver, args -> ")
                            argumentDispatch(function.parameters) { count ->
                                add(
                                    "(receiver as %T).%N(%L)",
                                    receiverType(function),
                                    function.name,
                                    callArguments(function.parameters, count),
                                )
                            }
                            add(" },\n")
                        }
                    }
                    function.invokable -> {
                        if (vararg) {
                            add(
                                "invoker = { receiver, args -> %N(receiver as %T, %L) },\n",
                                functionBridgeName(requireNotNull(owner), index),
                                ownerType(),
                                castArguments(function.parameters),
                            )
                        } else {
                            add("invoker = { receiver, args -> ")
                            argumentDispatch(function.parameters) { count ->
                                add(
                                    "(receiver as %T).%N(%L)",
                                    receiverType(function),
                                    function.name,
                                    callArguments(function.parameters, count),
                                )
                            }
                            add(" },\n")
                        }
                    }
                }
                unindent()
                add("),\n")
            }
            unindent()
            add(")")
        }
    }

    private fun CodeBlock.Builder.propertyList(properties: List<PropertyModel>): CodeBlock.Builder = apply {
        if (properties.isEmpty()) {
            add("emptyList()")
        } else {
            add("listOf(\n")
            indent()
            properties.forEach { property ->
                add("%T(\n", KmpNames.KMP_PROPERTY)
                indent()
                add("name = %S,\n", property.name)
                add("type = ").typeRef(property.type).add(",\n")
                add("isMutable = %L,\n", property.mutable)
                property.constructorParameterIndex?.let { index ->
                    add("constructorParameterIndex = %L,\n", index)
                }
                if (property.modifiers.isNotEmpty()) add("modifiers = ").modifierSet(property.modifiers).add(",\n")
                if (property.annotations.isNotEmpty()) add("annotations = ").annotationList(property.annotations).add(",\n")
                if (property.visibility != "PUBLIC") {
                    add("visibility = %T.%L,\n", KmpNames.KMP_VISIBILITY, property.visibility)
                }
                add("isReadable = %L,\n", property.readable)
                add("isWritable = %L,\n", property.writable)
                if (property.readable) {
                    add("getter = { receiver -> (receiver as %T).%N },\n", ownerType(), property.name)
                }
                if (property.writable) {
                    add(
                        "setter = { receiver, value -> (receiver as %T).%N = value as %T },\n",
                        ownerType(),
                        property.name,
                        property.type.castTypeName() ?: ANY.copy(nullable = true),
                    )
                }
                unindent()
                add("),\n")
            }
            unindent()
            add(")")
        }
    }

    private fun CodeBlock.Builder.enumEntryList(model: ClassModel): CodeBlock.Builder = apply {
        if (model.enumEntries.isEmpty()) {
            add("emptyList()")
        } else {
            add("listOf(\n")
            indent()
            model.enumEntries.forEach { entry ->
                add("%T(name = %S, ordinal = %L, annotations = ", KmpNames.KMP_ENUM_ENTRY, entry.name, entry.ordinal)
                annotationList(entry.annotations)
                add(", instance = %T.%N),\n", model.className, entry.name)
            }
            unindent()
            add(")")
        }
    }

    /** References to other classes' metadata values; qualified, since the class may be in another package. */
    private fun CodeBlock.Builder.linkedClassList(names: List<String>): CodeBlock.Builder = apply {
        if (names.isEmpty()) {
            add("emptyList()")
        } else {
            add("listOf(")
            names.forEachIndexed { index, name ->
                if (index > 0) add(", ")
                // A top-level `internal` property is reachable across packages when qualified.
                val prefix = name.substringBeforeLast('.', "")
                add("%L", if (prefix.isEmpty()) metadataValueName(name) else "$prefix.${metadataValueName(name)}")
            }
            add(")")
        }
    }

    private fun CodeBlock.Builder.nestedList(names: List<String>): CodeBlock.Builder = apply {        if (names.isEmpty()) {
            add("emptyList()")
        } else {
            add("listOf(")
            names.forEachIndexed { index, name ->
                if (index > 0) add(", ")
                add("%L", metadataValueName(name))
            }
            add(")")
        }
    }

    private fun CodeBlock.Builder.parameterList(parameters: List<ParameterModel>): CodeBlock.Builder = apply {
        if (parameters.isEmpty()) {
            add("emptyList()")
        } else {
            add("listOf(\n")
            indent()
            parameters.forEach { parameter ->
                add("%T(\n", KmpNames.KMP_PARAMETER)
                indent()
                add("name = %S,\n", parameter.name)
                add("type = ").typeRef(parameter.type).add(",\n")
                add("index = %L,\n", parameter.index)
                if (parameter.isVararg) add("isVararg = true,\n")
                if (parameter.hasDefault) add("hasDefault = true,\n")
                if (parameter.annotations.isNotEmpty()) {
                    add("annotations = ").annotationList(parameter.annotations).add(",\n")
                }
                unindent()
                add("),\n")
            }
            unindent()
            add(")")
        }
    }

    /**
     * The type a generated lambda casts its receiver to.
     *
     * A top-level extension is called exactly like a member function, `(receiver as User).toDto()`,
     * so the receiver is the extension's type rather than the class the metadata belongs to.
     */
    private fun receiverType(function: FunctionModel): TypeName =
        function.extensionReceiver?.castTypeName() ?: ownerType()

    /** The argument list of an inlined call: each parameter cast back to its declared type. */
    private fun callArguments(parameters: List<ParameterModel>, count: Int = parameters.size): CodeBlock =
        CodeBlock.builder().apply {
            parameters.take(count).forEachIndexed { position, parameter ->
                if (position > 0) add(", ")
                val castType = parameter.type.castTypeName() ?: ANY.copy(nullable = true)
                if (parameter.isVararg) {
                    add("*(args[%L] as %T)", parameter.index, arrayType(castType))
                } else {
                    add("args[%L] as %T", parameter.index, castType)
                }
            }
        }.build()

    /**
     * The argument counts the generated lambda accepts: the full list, plus every shorter tail whose
     * omitted parameters all declare a default. Those counts are contiguous, so they are written as
     * one `when (args.size)` instead of one lambda per count.
     */
    private fun allowedCounts(parameters: List<ParameterModel>): IntRange {
        val minimum = parameters.size - parameters.takeLastWhile { it.hasDefault }.size
        return minimum..parameters.size
    }

    /** Emits [call] for the full arity, or a `when (args.size)` over the allowed counts. */
    private inline fun CodeBlock.Builder.argumentDispatch(
        parameters: List<ParameterModel>,
        call: CodeBlock.Builder.(count: Int) -> Unit,
    ) {
        val counts = allowedCounts(parameters)
        if (counts.first == counts.last) {
            call(counts.first)
            return
        }
        add("when (args.size) {\n")
        indent()
        counts.forEach { count ->
            add("%L -> ", count)
            call(count)
            add("\n")
        }
        // The public entry points already reject other counts, so this branch is unreachable.
        add("else -> error(%S)\n", "unreachable: the runtime checks the argument count")
        unindent()
        add("}")
    }

    private fun arrayType(element: TypeName): TypeName = ClassName("kotlin", "Array").parameterizedBy(element)

    private fun ownerType(): TypeName = requireNotNull(owner) { "A class model must be set before writing members." }.ownerType()
}
