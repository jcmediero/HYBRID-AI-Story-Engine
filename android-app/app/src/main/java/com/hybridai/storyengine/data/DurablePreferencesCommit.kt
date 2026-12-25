package com.hybridai.storyengine.data

/**
 * A caller may proceed with work that depends on a persisted marker only after
 * SharedPreferences confirms the synchronous commit. Never downgrade this
 * contract to apply(), which cannot report durable success to the caller.
 */
internal object DurablePreferencesCommit {
    fun requireCommitted(commit: () -> Boolean, failureMessage: String) {
        check(commit()) { failureMessage }
    }
}
