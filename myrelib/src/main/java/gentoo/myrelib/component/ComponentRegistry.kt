package gentoo.myrelib.component

import gentoo.myrelib.util.cleanupAll
import kotlin.reflect.KClass

/** The ordered registry of components owned by one opmode session. */
class ComponentRegistry internal constructor(private val owner: Thread?, private val afterTick: () -> Unit) {
    constructor() : this(null, {})

    private val components = mutableMapOf<KClass<out Component>, Component>()
    private var ordered = emptyList<Component>()
    private var released = false

    /** A session accepts one instance of each concrete component class. */
    fun <T : Component> register(component: T): T {
        check(!released) { "Cannot register a component after release" }
        val type = component::class
        check(type !in components) { "Component ${type.java.name} is already registered" }
        components[type] = component
        ordered = if(component is ActionController) listOf(component) + ordered else ordered + component
        return component
    }

    operator fun <T : Component> get(type: KClass<T>): T =
        type.java.cast(components[type]) ?: error("Component ${type.java.name} is not registered")

    /** Releases all components in order, including those disabled for the run. */
    fun release() {
        if(released) return
        checkThread()
        released = true
        cleanupAll(*ordered.map { component -> { component.release() } }.toTypedArray())
    }

    fun tick() {
        tickComponents()
        if(!released) afterTick()
    }

    internal fun tickComponents() {
        if(released) return
        checkThread()
        for(component in ordered) {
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
