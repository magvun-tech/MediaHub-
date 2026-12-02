package ru.proektor.mediahub.util

import android.content.ComponentName
import android.content.Context
import android.content.Intent

object HomeNav {

    private const val STOCK_HOME = "com.mitv.tvhome.pub"

    fun openStandardMenu(context: Context): Boolean {
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
        val candidates = context.packageManager.queryIntentActivities(intent, 0)
            .map { it.activityInfo }
            .filter { it.packageName != context.packageName }

        val target = candidates.firstOrNull { it.packageName == STOCK_HOME }
            ?: candidates.firstOrNull()
            ?: return false

        context.startActivity(
            intent.setComponent(ComponentName(target.packageName, target.name))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
        return true
    }
}
