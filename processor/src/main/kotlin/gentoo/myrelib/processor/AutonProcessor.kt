package gentoo.myrelib.processor

import com.google.devtools.ksp.processing.CodeGenerator
import com.google.devtools.ksp.processing.Dependencies
import com.google.devtools.ksp.processing.KSPLogger
import com.google.devtools.ksp.processing.Resolver
import com.google.devtools.ksp.processing.SymbolProcessor
import com.google.devtools.ksp.processing.SymbolProcessorEnvironment
import com.google.devtools.ksp.processing.SymbolProcessorProvider
import com.google.devtools.ksp.symbol.ClassKind
import com.google.devtools.ksp.symbol.KSAnnotated
import com.google.devtools.ksp.symbol.KSClassDeclaration
import com.google.devtools.ksp.symbol.Modifier
import com.google.devtools.ksp.validate

class AutonProcessorProvider : SymbolProcessorProvider {
    override fun create(environment: SymbolProcessorEnvironment): SymbolProcessor =
        AllianceOpModeProcessor(environment.codeGenerator, environment.logger)
}

private enum class OpModeKind(val marker: String, val ftcAnnotation: String, val label: String) {
    AUTON(AUTON_ANNOTATION, FTC_AUTONOMOUS_ANNOTATION, "auton"),
    TELEOP(TELEOP_ANNOTATION, FTC_TELEOP_ANNOTATION, "teleop"),
}

private class AllianceOpModeProcessor(
    private val codeGenerator: CodeGenerator,
    private val logger: KSPLogger
) : SymbolProcessor {
    private val generatedClasses = mutableMapOf<String, String>()
    private val generatedRobotRegistrars = mutableSetOf<String>()

    override fun process(resolver: Resolver): List<KSAnnotated> {
        val declarations = resolver.getAllFiles()
            .flatMap { it.declarations }
            .filterIsInstance<KSClassDeclaration>()
            .toList()
        val deferred = declarations.filterNot(KSAnnotated::validate)

        declarations.asSequence()
            .filter(KSAnnotated::validate)
            .forEach { declaration ->
                declaration.allianceBaseKind()?.let { generateWrappers(declaration, it) }
                if(declaration.classKind == ClassKind.OBJECT && Modifier.PRIVATE !in declaration.modifiers) {
                    val isRobot = generateSequence(declaration.superclass()) { it.superclass() }
                        .any { it.qualifiedName?.asString() == BASE_ROBOT_CLASS }
                    if(isRobot) generateRobotRegistrar(declaration)
                }
            }

        return deferred
    }

    private fun KSClassDeclaration.allianceBaseKind(): OpModeKind? {
        if(classKind != ClassKind.CLASS || Modifier.OPEN !in modifiers || isAbstractClass()) return null

        var base = superclass()
        while(base != null) {
            val kinds = base.annotations.mapNotNull { annotation ->
                val name = annotation.annotationType.resolve().declaration.qualifiedName?.asString()
                OpModeKind.entries.firstOrNull { it.marker == name }
            }.toSet()
            if(kinds.size > 1) {
                logger.error("An alliance opmode base must use either @Auton or @Teleop", this)
                return null
            }
            if(kinds.isNotEmpty()) return kinds.single()

            // A concrete superclass already represents this branch.
            if(!base.isAbstractClass()) return null
            base = base.superclass()
        }
        return null
    }

    private fun KSClassDeclaration.superclass(): KSClassDeclaration? =
        superTypes
            .mapNotNull { it.resolve().declaration as? KSClassDeclaration }
            .firstOrNull { it.classKind == ClassKind.CLASS }

    private fun KSClassDeclaration.isAbstractClass(): Boolean =
        Modifier.ABSTRACT in modifiers || Modifier.SEALED in modifiers

    private fun generateRobotRegistrar(robot: KSClassDeclaration) {
        val qualifiedName = robot.qualifiedName?.asString() ?: return
        val containingFile = robot.containingFile ?: return
        if(!generatedRobotRegistrars.add(qualifiedName)) return

        val packageName = robot.packageName.asString()
        val registrarName = "${robot.simpleName.asString()}OpModeRegistrar"
        codeGenerator.createNewFile(
            dependencies = Dependencies(aggregating = false, containingFile),
            packageName = packageName,
            fileName = registrarName
        ).bufferedWriter().use { writer ->
            if(packageName.isNotEmpty()) {
                writer.appendLine("package $packageName")
                writer.appendLine()
            }
            writer.appendLine("""
                object $registrarName {
                    @JvmStatic
                    @$FTC_REGISTRAR_ANNOTATION
                    @Suppress("UNUSED_PARAMETER", "UNUSED_EXPRESSION")
                    fun initializeRobot(manager: $FTC_ANNOTATED_OPMODE_MANAGER) {
                        // Accessing the Kotlin object runs its singleton initializer.
                        $qualifiedName
                    }
                }
            """.trimIndent())
        }
    }

    private fun generateWrappers(declaration: KSClassDeclaration, kind: OpModeKind) {
        val opModeClasses = "Alliance ${kind.label} classes"
        val qualifiedName = declaration.qualifiedName?.asString()
        val containingFile = declaration.containingFile
        if(qualifiedName == null || containingFile == null) {
            logger.error("$opModeClasses must be top-level source declarations", declaration)
            return
        }
        if(declaration.parentDeclaration != null) {
            logger.error("$opModeClasses must be top-level", declaration)
            return
        }
        if(Modifier.PRIVATE in declaration.modifiers) {
            logger.error("$opModeClasses must be visible to generated wrappers", declaration)
            return
        }

        val constructor = declaration.primaryConstructor
        val parameters = constructor?.parameters.orEmpty()
        val acceptsAlliance = parameters.size == 1 &&
            parameters.single().type.resolve().declaration.qualifiedName?.asString() == ALLIANCE_CLASS
        if(!acceptsAlliance) {
            logger.error(
                "$opModeClasses must have exactly one constructor parameter of type $ALLIANCE_CLASS",
                declaration
            )
            return
        }
        if(constructor != null && Modifier.PRIVATE in constructor.modifiers) {
            logger.error("Alliance ${kind.label} constructors must be visible to generated wrappers", constructor)
            return
        }

        val generatedPackage = declaration.packageName.asString()
        val baseName = declaration.simpleName.asString()
        ALLIANCE_NAMES.forEach { enumName ->
            val displayName = enumName.lowercase().replaceFirstChar(Char::uppercase)
            val generatedName = "${displayName}_$baseName"
            val generatedQualifiedName = if(generatedPackage.isEmpty()) generatedName
                else "$generatedPackage.$generatedName"
            val previousDeclaration = generatedClasses.putIfAbsent(generatedQualifiedName, qualifiedName)
            if(previousDeclaration != null && previousDeclaration != qualifiedName) {
                logger.error(
                    "$generatedQualifiedName would be generated for more than one ${kind.label} class",
                    declaration
                )
                return@forEach
            }
            if(previousDeclaration == qualifiedName) return@forEach

            codeGenerator.createNewFile(
                dependencies = Dependencies(aggregating = false, containingFile),
                packageName = generatedPackage,
                fileName = generatedName
            ).bufferedWriter().use { writer ->
                if(generatedPackage.isNotEmpty()) {
                    writer.appendLine("package $generatedPackage")
                    writer.appendLine()
                }
                val preselect = if(kind == OpModeKind.AUTON) ", preselectTeleOp = \"${displayName}_Default\"" else ""
                writer.appendLine("@${kind.ftcAnnotation}(group = \"!$displayName\"$preselect)")
                writer.appendLine("class $generatedName : $qualifiedName($ALLIANCE_CLASS.$enumName)")
            }
        }
    }
}
