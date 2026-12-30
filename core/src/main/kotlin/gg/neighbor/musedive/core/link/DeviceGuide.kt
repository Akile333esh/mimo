// Copyright 2026 notef
// SPDX-License-Identifier: Apache-2.0

package gg.neighbor.musedive.core.link

/** The Markdown `device.guide` answer: how Muse sees and operates this phone. */
object DeviceGuide {
    val text: String = """
        # MuseDive Android Controller

        This gadget is the Mimo app running directly on the user's Android phone. It reads screen text through Android accessibility and requests owner approval for sensitive inputs in unprotected apps.

        ## How to operate any app (Observe -> Act -> Verify)

        1. **Observe:** `phone.tap`, `phone.key`, `phone.swipe`, `phone.back`, `phone.open`, `phone.home`, `phone.type` and `phone.run` return the screen `texts` after waiting for the screen to settle, plus `settled` and, when known, `screen_changed`. A quiet screen alone does not prove success. For a fresh read use `phone.screen` with `include_image=false, upload=false`.
        2. **Open an app:** Call `phone.open` with the app name (or its package name) and inspect the returned texts.
        3. **Tap anything:**
           - Tap a `label` or a text's `x, y` (its centre) from the latest texts. Omit `wait_s` to wait until the screen settles (recommended).
           - If the owner enabled screenshot sharing for this connection, request an image with `phone.screen` and `include_image=true`, or use `camera.capture`. The image is cropped to the active app window, so its origin can differ from display coordinates.
        4. **Type Japanese, English, or emoji:** Use `phone.type` with x,y or label (optional index) to tap the field first. Add enter=true to press Enter in the same call. committed=true means the field reads back the text. If Enter failed after committed=true, do not type the text again.
        5. **Verify the result:** The last action's texts usually suffice. Request an image with `phone.screen` or `camera.capture` only when you need to see icons or images.

        ## Notes
        - Coordinates are dp (density-independent pixels) with origin `(0, 0)` at the top-left of the whole screen, status bar included (typically about `411 x 914`).
        - Text entries may carry `editable`, `focused`, `checked`, `selected`, `hint` and `password`. Leave credential entry to the owner.
        - Taps, swipes, typing, and keys other than Back and Home require a one-time review, including equivalent plan steps. If declined, expired, or invalidated by a change of window, wait for the owner before trying again.
        - The phone must be unlocked; MuseDive cannot operate the lock screen.
        - Commands need MuseDive's accessibility service to be on. Call `device.health` if an action reports not ready. The owner can pause MuseDive or block apps; such commands fail with a message saying so.
        - Never assume a previous screen layout is still open; apps reopen wherever they were left.
    """.trimIndent()
}
