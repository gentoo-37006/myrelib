package gentoo.myrelib.component

import gentoo.myrelib.hardware.HardwareAccess

internal fun testActionController(disabled: Boolean = false) =
    Component.construct(HardwareAccess.empty(), disabled, ::ActionController)
