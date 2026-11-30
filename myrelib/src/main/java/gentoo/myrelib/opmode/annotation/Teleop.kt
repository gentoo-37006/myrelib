package gentoo.myrelib.opmode.annotation

/** Generates Blue and Red FTC teleop wrappers for direct subclasses in their own packages. */
@Target(AnnotationTarget.CLASS)
@Retention(AnnotationRetention.BINARY)
annotation class Teleop
