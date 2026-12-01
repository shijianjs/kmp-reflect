package io.github.shijianjs.kmp.reflect.ksp

import com.squareup.kotlinpoet.ANY
import com.squareup.kotlinpoet.CodeBlock
import com.squareup.kotlinpoet.FileSpec
import com.squareup.kotlinpoet.FunSpec
import com.squareup.kotlinpoet.KModifier
import com.squareup.kotlinpoet.MAP
import com.squareup.kotlinpoet.ParameterSpec
import com.squareup.kotlinpoet.ParameterizedTypeName.Companion.parameterizedBy
import com.squareup.kotlinpoet.PropertySpec
import com.squareup.kotlinpoet.STRING
import com.squareup.kotlinpoet.TypeSpec

/**
 * Writes the proxy class generated for an interface.
 *
 * Every abstract member forwards to `KmpInvocationHandler` with the reflected function it maps to, so
 * the proxy exists as ordinary Kotlin code on every target — there is no `java.lang.reflect.Proxy`
 * here.
 */
internal class ProxyWriter(private val metadataWriter: MetadataWriter) {
    /** The file carrying the proxy class for [model], whose `proxyable` flag must be `true`. */
    fun file(model: ClassModel): FileSpec {
        val functions = model.proxyFunctions
        val proxy = TypeSpec.classBuilder(proxyClassName(model.qualifiedName))
            .addModifiers(KModifier.INTERNAL)
            .addSuperinterface(model.ownerType())
            .primaryConstructor(
                FunSpec.constructorBuilder()
                    .addParameter("kmpClass", KmpNames.KMP_CLASS)
                    .addParameter("handler", KmpNames.KMP_INVOCATION_HANDLER)
                    .build(),
            )
            .addProperty(
                PropertySpec.builder("kmpClass", KmpNames.KMP_CLASS, KModifier.PRIVATE)
                    .initializer("kmpClass")
                    .build(),
            )
            .addProperty(
                PropertySpec.builder("handler", KmpNames.KMP_INVOCATION_HANDLER, KModifier.PRIVATE)
                    .initializer("handler")
                    .build(),
            )
        // Members inherited from a reflected supertype are not in `kmpClass.functions`, so the proxy
        // resolves by signature against `allFunctions()` instead of indexing the declared list.
        proxy.addProperty(
            PropertySpec.builder("kmpFunctions", MAP.parameterizedBy(STRING, KmpNames.KMP_FUNCTION), KModifier.PRIVATE)
                .initializer("kmpClass.allFunctions().associateBy { it.signature }")
                .build(),
        )
        functions.forEachIndexed { index, function ->
            proxy.addProperty(
                PropertySpec.builder(accessorName(index), KmpNames.KMP_FUNCTION, KModifier.PRIVATE)
                    .initializer("kmpFunctions.getValue(%S)", function.signature)
                    .build(),
            )
            proxy.addFunction(overrideFunction(model, function, index))
        }
        return FileSpec.builder(model.packageName, proxyFileName(model.qualifiedName))
            .addAnnotation(metadataWriter.fileSuppress())
            .addType(proxy.build())
            .build()
    }

    private fun overrideFunction(model: ClassModel, function: FunctionModel, index: Int): FunSpec {
        val builder = FunSpec.builder(function.name).addModifiers(KModifier.OVERRIDE, KModifier.PUBLIC)
        // A `suspend` member keeps its modifier in the override and goes through the handler's
        // suspend entry point, so the proxy suspends exactly where the interface would.
        if (function.isSuspend) builder.addModifiers(KModifier.SUSPEND)
        function.parameters.forEach { parameter ->
            val type = parameter.type.castTypeName() ?: ANY.copy(nullable = true)
            val spec = ParameterSpec.builder(parameter.name, type)
            if (parameter.isVararg) spec.addModifiers(KModifier.VARARG)
            builder.addParameter(spec.build())
        }
        val arguments = CodeBlock.builder().apply {
            add("this, %L, listOf(", accessorName(index))
            function.parameters.forEachIndexed { position, parameter ->
                if (position > 0) add(", ")
                add("%N", parameter.name)
            }
            add(")")
        }.build()
        val returnType = function.returnType.castTypeName()
        val entryPoint = if (function.isSuspend) "invokeSuspend" else "invoke"
        builder.returns(returnType ?: ANY.copy(nullable = true))
        if (function.returnType.qualifiedName == "kotlin.Unit") {
            builder.addStatement("handler.%L(%L)", entryPoint, arguments)
        } else {
            builder.addStatement(
                "return handler.%L(%L) as %T",
                entryPoint,
                arguments,
                returnType ?: ANY.copy(nullable = true),
            )
        }
        return builder.build()
    }

    private fun accessorName(index: Int): String = "kmpFunction$index"

    private fun proxyFileName(qualifiedName: String): String =
        "KmpProxy_" + qualifiedName.replace('.', '_').replace('$', '_')
}
