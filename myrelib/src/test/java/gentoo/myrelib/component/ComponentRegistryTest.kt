package gentoo.myrelib.component

import gentoo.myrelib.action.Action
import gentoo.myrelib.action.actionType
import gentoo.myrelib.hardware.HardwareAccess
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertThrows
import org.junit.Test

private class FakeComponent(
    private val name: String,
    private val log: MutableList<String>,
    private val detachFailure: Throwable? = null,
) : Component() {
    var ticks = 0
        private set
    var detaches = 0
        private set

    override fun tick() {
        ticks++
        log.add(name)
    }

    override fun onDetach() {
        detaches++
        log.add("$name:detach")
        detachFailure?.let { throw it }
    }
}

class ComponentRegistryTest {
    private val log = mutableListOf<String>()

    private fun ComponentRegistry.attach(vararg disabledNames: String) {
        val config = ComponentConfig.Instance(disabledNames.associateWith { true })
        attach(HardwareAccess.empty(), config)
    }

    @Test
    fun `every enabled component is ticked, in order`() {
        val first = FakeComponent("first", log)
        val second = FakeComponent("second", log)

        val registry = ComponentRegistry()
        registry.register("first", first)
        registry.register("second", second)
        registry.attach()
        registry.tick()

        assertEquals(listOf("first", "second"), log)
    }

    @Test
    fun `a disabled component is not ticked`() {
        val enabled = FakeComponent("enabled", log)
        val disabled = FakeComponent("disabled", log)

        val registry = ComponentRegistry()
        registry.register("enabled", enabled)
        registry.register("disabled", disabled)
        registry.attach("disabled")
        registry.tick()

        assertEquals(listOf("enabled"), log)
        assertEquals(0, disabled.ticks)
    }

    @Test
    fun `register keeps the concrete reference and adds it to the loop`() {
        val registry = ComponentRegistry()
        val component = FakeComponent("component", log)
        val name = "component"

        val registered = registry.register(name, component)
        registry.attach()
        registry.tick()

        assertEquals(component, registered)
        assertEquals(component, registry[name])
        assertEquals(1, component.ticks)
    }

    @Test
    fun `a key cannot be registered twice`() {
        val registry = ComponentRegistry()
        val name = "component"
        registry.register(name, FakeComponent("first", log))

        assertThrows(IllegalStateException::class.java) {
            registry.register(name, FakeComponent("second", log))
        }
    }

    @Test
    fun `looking up an unregistered key fails clearly`() {
        val registry = ComponentRegistry()
        assertThrows(IllegalStateException::class.java) { registry["missing"] }
    }

    @Test
    fun `actions are ticked before the components they command`() {
        // an action that sets a motor power has to run before the component
        // applies it, otherwise every action lands a loop late
        val controller = ActionController()
        val logging by actionType {
            object : Action() {
                override fun canContinue() = true
                override fun tick() {
                    log.add("action")
                }
            }
        }
        val registry = ComponentRegistry().apply {
            register("component", FakeComponent("component", log))
            register("actions", controller)
            attach()
        }
        controller.submit(logging)
        registry.tick()

        assertEquals(listOf("action", "component"), log)
    }

    @Test
    fun `a disabled action controller still ticks without running anything`() {
        // the registry applies the same immutable disabled gate to every component
        val controller = ActionController()
        val logging by actionType {
            object : Action() {
                override fun canContinue() = true
                override fun tick() {
                    log.add("action")
                }
            }
        }
        val registry = ComponentRegistry().apply {
            register("component", FakeComponent("component", log))
            register("actions", controller)
            attach("actions")
        }
        controller.submit(logging)
        registry.tick()

        assertEquals(listOf("component"), log)
    }

    @Test
    fun `a registry with no action controller is fine`() {
        ComponentRegistry().apply {
            register("component", FakeComponent("component", log))
            attach()
        }.tick()
        assertEquals(listOf("component"), log)
    }

    @Test
    fun `an empty registry is fine`() {
        ComponentRegistry().tick()
        assertEquals(emptyList<String>(), log)
    }

    @Test
    fun `detaching tears every component down once`() {
        val first = FakeComponent("first", log)
        val second = FakeComponent("second", log)
        val registry = ComponentRegistry().apply {
            register("first", first)
            register("second", second)
            attach()
        }

        registry.detach()
        registry.detach()

        assertEquals(1, first.detaches)
        assertEquals(1, second.detaches)
    }

    @Test
    fun `detaching tears down disabled components too`() {
        val disabled = FakeComponent("disabled", log)

        ComponentRegistry().apply {
            register("disabled", disabled)
            attach("disabled")
        }.detach()

        assertEquals(1, disabled.detaches)
    }

    @Test
    fun `detach attempts every component and preserves failures in order`() {
        val firstFailure = IllegalStateException("first detach failed")
        val laterFailure = AssertionError("disabled detach failed")
        val first = FakeComponent("first", log, detachFailure = firstFailure)
        val disabled = FakeComponent("disabled", log, detachFailure = laterFailure)
        val last = FakeComponent("last", log)
        val registry = ComponentRegistry().apply {
            register("first", first)
            register("disabled", disabled)
            register("last", last)
            attach("disabled")
        }

        val failure = assertThrows(IllegalStateException::class.java) { registry.detach() }

        assertEquals(listOf("first:detach", "disabled:detach", "last:detach"), log)
        listOf(first, disabled, last).forEach { assertEquals(1, it.detaches) }
        assertSame(firstFailure, failure)
        assertEquals(listOf(laterFailure), failure.suppressed.toList())
    }

    @Test
    fun `rethrowing the same detach failure does not abort remaining cleanup`() {
        val sharedFailure = IllegalStateException("shared hardware failure")
        val registry = ComponentRegistry().apply {
            register("first", FakeComponent("first", log, detachFailure = sharedFailure))
            register("second", FakeComponent("second", log, detachFailure = sharedFailure))
            register("last", FakeComponent("last", log))
            attach()
        }

        val failure = assertThrows(IllegalStateException::class.java) { registry.detach() }

        assertSame(sharedFailure, failure)
        assertEquals(emptyList<Throwable>(), failure.suppressed.toList())
        assertEquals(listOf("first:detach", "second:detach", "last:detach"), log)
    }

    @Test
    fun `a component that never ticked can still be detached`() {
        val component = FakeComponent("component", log)
        ComponentRegistry().apply {
            register("component", component)
            attach()
        }.detach()
        assertEquals(0, component.ticks)
        assertEquals(1, component.detaches)
    }

    @Test
    fun `detaching an empty list is fine`() {
        ComponentRegistry().apply { attach() }.detach()
    }

    @Test
    fun `ticking repeatedly keeps ticking each component once`() {
        val component = FakeComponent("component", log)
        val registry = ComponentRegistry().apply {
            register("component", component)
            attach()
        }

        repeat(5) { registry.tick() }

        assertEquals(5, component.ticks)
    }
}
