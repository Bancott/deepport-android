package io.github.bancott.deepport.data.dsh.remote

import android.content.Context
import io.github.bancott.deepport.ui.chat.DshMenuOption

/**
 * DSH 会话设置的统一持有者：
 * - 新对话先记在内存里，建会话后按「权限 → 模式 → 模型 → 智能体」顺序下发；
 * - 已有会话则逐项即时下发。
 */
class DshConversationConfig {

    var permission: DshMenuOption = PERMISSIONS[1]
    var preset: DshMenuOption? = null
    var model: DshMenuOption? = null
    var provider: String? = null
    var effort: DshMenuOption = EFFORTS[1]
    var agentTeam: Boolean = false

    /** 建会话后按顺序应用所有暂存设置。 */
    suspend fun applyAll(context: Context, sessionId: String) {
        DshRepository.selectPermission(context, sessionId, permission.id)
        preset?.let { DshRepository.selectPreset(context, sessionId, it.id) }
        model?.let { m ->
            val p = provider
            if (p != null) DshRepository.selectModel(context, sessionId, p, m.id, effort.id)
        }
        if (agentTeam) DshRepository.setAgentTeam(context, sessionId, true)
    }

    /** 已有会话上的单项变更。 */
    suspend fun applyPermission(context: Context, sessionId: String) {
        DshRepository.selectPermission(context, sessionId, permission.id)
    }

    suspend fun applyPreset(context: Context, sessionId: String) {
        preset?.let { DshRepository.selectPreset(context, sessionId, it.id) }
    }

    suspend fun applyModel(context: Context, sessionId: String) {
        model?.let { m ->
            val p = provider
            if (p != null) DshRepository.selectModel(context, sessionId, p, m.id, effort.id)
        }
    }

    suspend fun applyAgentTeam(context: Context, sessionId: String) {
        DshRepository.setAgentTeam(context, sessionId, agentTeam)
    }

    companion object {
        val PERMISSIONS = listOf(
            DshMenuOption("read-only", "仅可查看", io.github.bancott.deepport.R.drawable.dsh_perm_read),
            DshMenuOption("workspace-write", "工作区内修改", io.github.bancott.deepport.R.drawable.dsh_perm_write),
            DshMenuOption("danger-full-access", "完全权限", io.github.bancott.deepport.R.drawable.dsh_perm_full),
        )
        val PRESET_LABELS = mapOf(
            "standard" to "标准模式",
            "ptc" to "PTC 模式",
            "minimal" to "极简模式",
            "creative" to "创造模式",
            "plan" to "计划模式",
            "ask" to "问答模式",
            "debug" to "调试模式",
        )
        val EFFORTS = listOf(
            DshMenuOption("off", "关闭"),
            DshMenuOption("low", "低"),
            DshMenuOption("high", "高"),
            DshMenuOption("max", "最高"),
        )
    }
}
