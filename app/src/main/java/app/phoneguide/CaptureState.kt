package app.phoneguide

import android.app.Application
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Keep the output handle across camera recreation. Private message drafts stay in memory. */
internal class CaptureState(application: Application, private val state: SavedStateHandle) : AndroidViewModel(application) {
    var output: String?
        get() = state["output"]
        set(value) { state["output"] = value }

    var saving by mutableStateOf(false)
        private set
    var saved by mutableStateOf<Boolean?>(state["saved"])
        private set

    init { state.get<Int>("result")?.let(::finish) }

    fun clearNotice() {
        saved = null
        state.remove<Boolean>("saved")
    }

    fun finish(code: Int) {
        val uri = output?.let(Uri::parse) ?: return
        if (saving) return
        saving = true
        state["result"] = code
        viewModelScope.launch {
            saved = withContext(Dispatchers.IO) { WorkflowLauncher.finish(getApplication(), uri, code) }
            state["saved"] = saved
            state.remove<Int>("result")
            output = null
            saving = false
        }
    }
}
