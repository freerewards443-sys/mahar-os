package os.mahar.ai

/**
 * Chal rahe agent kaam ki halat — Pause/Stop/status/confirmation.
 * MainActivity aur OverlayService dono isi se baat karte hain.
 */
object AgentState {
    @Volatile var running = false
    @Volatile var paused = false
    @Volatile var stopped = false
    @Volatile var status: String = ""

    /** Status badle to UI (chat step log / floating bar) ko khabar. */
    @Volatile var statusListener: ((String) -> Unit)? = null

    /**
     * Khatarnak kaam (send/pay/delete/allow app) se pehle user se poochna.
     * Handler background thread ko rok kar jawab deta hai (true = ijazat).
     * MainActivity isay set karta hai; na ho to ijazat nahi milti.
     */
    @Volatile var confirmHandler: ((String) -> Boolean)? = null

    /** Bubble voice hukum yahan ata hai — MainActivity isay chat me bhejta hai. */
    @Volatile var voiceCommandHandler: ((String) -> Unit)? = null

    fun begin() { running = true; paused = false; stopped = false }
    fun end() { running = false; paused = false; updateStatus("") }

    fun updateStatus(s: String) {
        status = s
        try { statusListener?.invoke(s) } catch (e: Exception) { }
        OverlayService.updateStatus(s)
    }

    /** Pause ho to ruko; Stop ho to true wapas (kaam band karo). */
    fun waitIfPaused(): Boolean {
        while (paused && !stopped) {
            try { Thread.sleep(250) } catch (e: InterruptedException) { return true }
        }
        return stopped
    }

    fun confirm(question: String): Boolean {
        val h = confirmHandler ?: return false
        return try { h(question) } catch (e: Exception) { false }
    }
}
