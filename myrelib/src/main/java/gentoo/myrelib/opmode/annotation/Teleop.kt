package gentoo.myrelib.opmode.annotation

/**
 * Marks a base for alliance-neutral FTC teleops.
 * KSP follows abstract subclasses and generates Blue and Red wrappers in the package
 * of the first concrete, open class on each branch.
 */
@Target(AnnotationTarget.CLASS)
@Retention(AnnotationRetention.BINARY)
annotation class Teleop
