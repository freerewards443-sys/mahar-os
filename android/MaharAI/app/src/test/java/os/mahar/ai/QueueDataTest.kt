package os.mahar.ai

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class QueueDataTest {

    @Test fun riskyCommandsDetected() {
        // Paisa / payment
        assertTrue(OfflineQueue.isRisky("Ali ko 500 paisa bhej do"))
        assertTrue(OfflineQueue.isRisky("bill pay kar do"))
        assertTrue(OfflineQueue.isRisky("payment kar do Daraz par"))
        // Delete
        assertTrue(OfflineQueue.isRisky("purani photos delete kar do"))
        // Message bhejna
        assertTrue(OfflineQueue.isRisky("WhatsApp par message bhejo"))
        assertTrue(OfflineQueue.isRisky("send message to Ali"))
        // Password / OTP
        assertTrue(OfflineQueue.isRisky("mera password batao"))
        assertTrue(OfflineQueue.isRisky("OTP code likh do"))
        // Order
        assertTrue(OfflineQueue.isRisky("Daraz se shoes order karo"))
        assertTrue(OfflineQueue.isRisky("place order kar do"))
        // Case farq nahi padta
        assertTrue(OfflineQueue.isRisky("DELETE KARO SAB"))
    }

    @Test fun safeCommandsNotRisky() {
        assertFalse(OfflineQueue.isRisky("YouTube kholo"))
        assertFalse(OfflineQueue.isRisky("aaj mausam kaisa hai"))
        assertFalse(OfflineQueue.isRisky("torch jalao"))
        assertFalse(OfflineQueue.isRisky("mujhe aik kahani sunao"))
        assertFalse(OfflineQueue.isRisky("battery kitni hai"))
        assertFalse(OfflineQueue.isRisky(""))
    }

    @Test fun dataBachaoTruthTable() {
        // Data Bachao OFF: download hamesha chalegi
        assertTrue(DataBachao.canBigDownload(on = false, wifi = true))
        assertTrue(DataBachao.canBigDownload(on = false, wifi = false))
        // Data Bachao ON: sirf Wi-Fi par
        assertTrue(DataBachao.canBigDownload(on = true, wifi = true))
        assertFalse(DataBachao.canBigDownload(on = true, wifi = false))
    }

    @Test fun blockedMessageRomanUrdu() {
        assertTrue(DataBachao.BLOCKED_MSG.contains("Data Bachao ON hai"))
        assertTrue(DataBachao.BLOCKED_MSG.contains("Wi-Fi"))
    }
}
