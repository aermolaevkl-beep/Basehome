package com.example.basehome

import android.text.SpannableString
import android.widget.TextView

object RankHelper {
    @JvmOverloads
    fun bindName(
        textView: TextView,
        userId: String?,
        userName: String?,
        prefix: CharSequence = "",
        suffix: CharSequence = "",
    ) {
        textView.text = formatNameWithRank(userId, userName, prefix, suffix)
    }

    fun formatNameWithRank(
        userId: String?,
        userName: String?,
        prefix: CharSequence = "",
        suffix: CharSequence = "",
    ): CharSequence {
        val name = userName ?: "Аноним"
        val top3 = UserRank.top3UserIds
        val rankName = if (userId == null || top3.isEmpty()) {
            name
        } else when (userId) {
            top3.getOrNull(0) -> "$name 👑"
            top3.getOrNull(1) -> "$name 🥈"
            top3.getOrNull(2) -> "$name 🥉"
            else -> name
        }
        return SpannableString("$prefix$rankName$suffix")
    }
}
