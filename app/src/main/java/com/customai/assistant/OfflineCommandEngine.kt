package com.customai.assistant

/**
 * Instant, zero-latency, 100% offline phone command router.
 * Executes common device actions directly without calling any AI API.
 */
class OfflineCommandEngine(private val deviceActions: DeviceActions) {

    fun tryExecute(rawInput: String, config: AssistantConfig): AgentResult? {
        val text = rawInput.trim().lowercase()
        val acc = PhoneControlAccessibilityService.instance

        // Battery
        if (text.contains("battery") || text.contains("charging") || text.contains("बैटरी")) {
            return AgentResult(deviceActions.getBatteryStatus(), "Offline • Battery")
        }

        // Time / date
        if (text in setOf("time", "what time is it", "date", "today", "समय", "टाइम")) {
            return AgentResult(deviceActions.getTimeAndDate(), "Offline • Clock")
        }

        // Notifications
        if (text.contains("notification") || text.contains("notif") || text.contains("what did i miss") || text.contains("नोटिफिकेशन")) {
            val summary = if (AssistantNotificationListener.isConnected) {
                AssistantNotificationListener.getSummary(8)
            } else {
                "Enable Notification Access in Customize first."
            }
            return AgentResult(summary, "Offline • Notifications")
        }

        // Volume
        val volRegex = Regex("(?:volume|vol|आवाज़|आवाज).*?(\\d{1,3})")
        volRegex.find(text)?.let { m ->
            val pct = m.groupValues[1].toIntOrNull() ?: 50
            return AgentResult(deviceActions.setMediaVolumePercent(pct), "Offline • Volume")
        }
        if (text == "mute" || text == "silent volume") {
            return AgentResult(deviceActions.setMediaVolumePercent(0), "Offline • Volume")
        }
        if (text == "max volume" || text == "full volume") {
            return AgentResult(deviceActions.setMediaVolumePercent(100), "Offline • Volume")
        }

        // Alarm e.g. "alarm 7:30" or "set alarm for 6"
        val alarmRegex = Regex("alarm.*?(\\d{1,2})(?::(\\d{2}))?")
        alarmRegex.find(text)?.let { m ->
            val h = m.groupValues[1].toIntOrNull() ?: return null
            val min = m.groupValues[2].toIntOrNull() ?: 0
            if (h in 0..23 && min in 0..59) {
                return AgentResult(deviceActions.setAlarm(h, min), "Offline • Alarm")
            }
        }

        // Open app e.g. "open youtube", "launch camera"
        val openRegex = Regex("^(?:open|launch|start|खोलो)\\s+(.+)$")
        openRegex.find(text)?.let { m ->
            val app = m.groupValues[1].trim()
            if (app.length in 2..30) {
                return AgentResult(deviceActions.openApp(app), "Offline • Open App")
            }
        }

        // Navigation & screen actions
        if (text == "go home" || text == "home" || text == "home screen") {
            val ok = acc?.pressHome() == true
            return AgentResult(if (ok) "Went home." else "Enable Screen Access in Customize.", "Offline • Home")
        }
        if (text == "go back" || text == "back") {
            val ok = acc?.pressBack() == true
            return AgentResult(if (ok) "Went back." else "Enable Screen Access in Customize.", "Offline • Back")
        }
        if (text == "scroll" || text == "scroll down") {
            val ok = acc?.scrollForward() == true
            return AgentResult(if (ok) "Scrolled down." else "Nothing scrollable or Screen Access off.", "Offline • Scroll")
        }
        if (text == "read screen" || text == "what's on my screen" || text == "screen text") {
            return AgentResult(acc?.readScreenText(1800) ?: "Enable Screen Access in Customize.", "Offline • Read Screen")
        }
        if (text == "quick settings" || text == "control center") {
            val ok = acc?.openQuickSettings() == true
            return AgentResult(if (ok) "Opened quick settings." else "Enable Screen Access in Customize.", "Offline • Quick Settings")
        }
        if (text == "notification shade" || text == "open notifications") {
            val ok = acc?.openNotifications() == true
            return AgentResult(if (ok) "Opened notification shade." else "Enable Screen Access in Customize.", "Offline • Shade")
        }

        // Tap / Type with safety blocklist
        val blocked = config.blockedPackages.split(",").map { it.trim() }.filter { it.isNotEmpty() }
        val activePkg = acc?.getCurrentPackage().orEmpty()
        val tapRegex = Regex("^(?:tap|click|press)\\s+(.+)$")
        tapRegex.find(text)?.let { m ->
            if (blocked.any { it.equals(activePkg, ignoreCase = true) }) {
                return AgentResult("Blocked by safety rule inside $activePkg.", "Offline • Safety")
            }
            val target = m.groupValues[1].trim()
            val ok = acc?.tapByText(target) == true
            return AgentResult(if (ok) "Tapped '$target'." else "Could not find '$target' on screen.", "Offline • Tap")
        }

        return null
    }
}
