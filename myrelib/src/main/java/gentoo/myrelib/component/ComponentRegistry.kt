package gentoo.myrelib.component

import gentoo.myrelib.util.cleanupAll

/** The ordered registry of components owned by one opmode's robot instance. */
class ComponentRegistry internal constructor(private val owner: Thread?, private val afterTick: () -> Unit) {
    constructor() : this(null, {})

    private val components = ComponentMap()
    private var released = false

    /**
     * Registers a component under its configuration key and returns the same
     * concrete reference. A key can be registered only once per robot.
     */
    fun <T : Component> register(name: String, component: T): T {
        check(!released) { "Cannot register a component after release" }
        check(name !in components) { "Component '$name' is already registered" }
        components[name] = component
        return component
    }

    /** Retrieves a registered component by its declaration name. */
    operator fun get(name: String): Component = components[name]
        ?: throw IllegalStateException("Component '$name' is not registered")

    /** Releases all components in order, including those disabled for the run. */
    fun release() {
        if(released) return
        checkThread()
        released = true
        cleanupAll(*components.values.map { component -> { component.release() } }.toTypedArray())
    }

    fun tick() {
        tickComponents()
        if(!released) afterTick()
    }

    internal fun tickComponents() {
        if(released) return
        checkThread()
        for(component in components.values) {
            if(released) return
            if(!component.disabled) {
                component.tick()
            }
        }
    }

    private fun checkThread() {
        check(owner == null || owner === Thread.currentThread()) { "Components may only run on the opmode thread" }
    }
}
