package os.mahar.ai

/**
 * Chal rahe agent kaam ki halat — SINGLE SOURCE OF TRUTH.
 * MainActivity (chat) aur OverlayService (bubble) dono yahin se parhte
 * hain; koi apni alag copy nahi rakhta, is liye background/UI desync
 * nahi hota. Har tabdeeli par seq barhta hai; UI resume par snapshot
 * se dobara sync ho jati hai (stale UI nahi).
 */
object AgentState {
    @Volatile var running = false
        private set
    @Volatile var paused = false
    @Volatile var stopped = false
    @Volatile var status: String = ""
        private set
    @Volatile var seq: Long = 0
        private set
    @Volatile var heartbeatAt: Long = 0
        private set

    data class Snapshot(val running: Boolean, val paused: Boolean,
                        val stopped: Boolean, val status: String,
                        val seq: Long)

    fun snapshot(): Snapshot =
        Snapshot(running, paused, stopped, status, seq)

    private val listeners =
        java.util.concurrent.CopyOnWriteArraySet<(Snapshot) -> Unit>()

    /** Lifecycle-safe: onResume me add, onPause/onDestroy me remove. */
    fun addListener(l: (Snapshot) -> Unit) {
        listeners.add(l)
        try { l(snapshot()) } catch (e: Exception) { }
    }
    fun removeListener(l: (Snapshot) -> Unit) { listeners.remove(l) }

    /** Purana single-listener rasta (compat) — naya code addListener use kare. */
    @Volatile var statusListener: ((String) -> Unit)? = null

    /** User confirmation ka intezaar — watchdog isay freeze nahi samajhta. */
    @Volatile var waitingConfirm = false
    @Volatile var confirmHandler: ((String) -> Boolean)? = null
    @Volatile var voiceCommandHandler: ((String) -> Unit)? = null

    @Synchronized
    fun begin() {
        running = true; paused = false; stopped = false
        heartbeatAt = System.currentTimeMillis()
        publish()
    }

    @Synchronized
    fun end() {
        running = false; paused = false
        status = ""
        publish()
    }

    @Synchronized
    fun updateStatus(s: String) {
        heartbeatAt = System.currentTimeMillis()
        if (s == status) return // wahi status dobara = UI churn nahi
        status = s
        publish()
    }

    fun beat() { heartbeatAt = System.currentTimeMillis() }

    private fun publish() {
        seq++
        val snap = snapshot()
        for (l in listeners) try { l(snap) } catch (e: Exception) { }
        try { statusListener?.invoke(snap.status) } catch (e: Exception) { }
        OverlayService.updateStatus(snap.status)
    }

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
