package autojs6.mobile.studio.ui.state

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/** 全局反馈：忙碌提示、通知横幅、错误横幅。所有功能持有者共享同一实例。 */
data class FeedbackState(
    val busy: String? = null,
    val notice: String? = null,
    val error: String? = null,
)

class FeedbackHolder {
    private val _state = MutableStateFlow(FeedbackState())
    val state: StateFlow<FeedbackState> = _state.asStateFlow()

    val isBusy: Boolean get() = _state.value.busy != null

    fun update(transform: (FeedbackState) -> FeedbackState) = _state.update(transform)
    fun notice(message: String?) = _state.update { it.copy(notice = message) }
    fun error(message: String?) = _state.update { it.copy(error = message) }
    fun busy(message: String?) = _state.update { it.copy(busy = message) }
    fun report(error: Throwable) = error(error.message ?: "操作失败")
}
