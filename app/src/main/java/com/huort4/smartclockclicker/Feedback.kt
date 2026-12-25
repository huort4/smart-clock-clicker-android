package com.huort4.smartclockclicker

/**
 * Result of a button press. MainActivity shows [text] as a Toast and in a status line, and
 * [recordFeedback] writes it into [Diagnostics] so every press leaves a visible trace.
 */
data class ActionFeedback(val isError: Boolean, val text: String) {
    companion object {
        fun ok(text: String) = ActionFeedback(false, text)
        fun error(text: String) = ActionFeedback(true, text)
    }
}

const val FEEDBACK_TEST_NO_PERMISSION =
    "برای تست، اول اجازه «نمایش روی برنامه‌های دیگر» را بدهید"
const val FEEDBACK_TEST_SHOWN =
    "دکمه شناور ✔ نمایش داده شد. برای بستن، روی آن بزنید"
const val FEEDBACK_POWER_OFF = "کلیکر خاموش شد"
const val FEEDBACK_POWER_ON = "کلیکر روشن شد ✓"
const val FEEDBACK_POWER_ON_WARNING =
    "کلیکر روشن شد، ولی دکمه شناور دیده نمی‌شود چون سرویس دسترس‌پذیری وصل نیست"
const val FEEDBACK_FLOATING_RUNNING = "دکمه شناور زده شد: کلیکر شروع کرد"
const val FEEDBACK_FLOATING_STOPPED = "دکمه شناور زده شد: کلیکر متوقف شد"
const val FEEDBACK_FLOATING_OFF = "کلیکر خاموش است — اول «روشن کردن» را بزنید"
const val FEEDBACK_FLOATING_CLOSED = "دکمه ✕ زده شد: کلیکر خاموش شد"
const val FEEDBACK_TEST_BUTTON_WORKS = "دکمه شناور کار می‌کند ✓"

/** Message for the «تست: نمایش دکمه شناور» button. Never empty. */
fun overlayTestFeedback(permissionGranted: Boolean, shown: Boolean, error: String?): ActionFeedback = when {
    !permissionGranted -> ActionFeedback(true, FEEDBACK_TEST_NO_PERMISSION)
    shown -> ActionFeedback(false, FEEDBACK_TEST_SHOWN)
    else -> ActionFeedback(
        true,
        "دکمه شناور نمایش داده نشد: " + (error?.takeIf { it.isNotBlank() } ?: "پنجره اضافه نشد")
    )
}

fun powerOffFeedback(): ActionFeedback = ActionFeedback(false, FEEDBACK_POWER_OFF)

fun powerOnFeedback(accessibilityConnected: Boolean): ActionFeedback =
    if (accessibilityConnected) ActionFeedback(false, FEEDBACK_POWER_ON)
    else ActionFeedback(false, "⚠ " + FEEDBACK_POWER_ON_WARNING)

fun floatingToggleFeedback(powered: Boolean, running: Boolean): ActionFeedback = when {
    !powered -> ActionFeedback(true, FEEDBACK_FLOATING_OFF)
    running -> ActionFeedback(false, FEEDBACK_FLOATING_RUNNING)
    else -> ActionFeedback(false, FEEDBACK_FLOATING_STOPPED)
}

fun floatingCloseFeedback(): ActionFeedback = ActionFeedback(false, FEEDBACK_FLOATING_CLOSED)

/** Message for a button handler that threw an exception. Never silent. */
fun failureFeedback(action: String, e: Throwable?): ActionFeedback {
    val detail = if (e == null) "خطای ناشناخته"
    else "${e.javaClass.simpleName}: ${e.message ?: "بدون پیام"}"
    return ActionFeedback(true, "$action نشد — $detail")
}

/** Writes the feedback to Diagnostics: errors go to «آخرین خطا», all items to the event log. */
fun recordFeedback(action: String, fb: ActionFeedback) {
    if (fb.isError) {
        Diagnostics.error("دکمه", "$action: ${fb.text}")
    } else {
        Diagnostics.log("دکمه", "$action: ${fb.text}")
    }
}
