package com.tailortwins.viste.util

import android.content.Context
import android.content.Intent
import com.tailortwins.viste.model.UserProfile
import com.tailortwins.viste.ui.admin.AdminDashboardActivity
import com.tailortwins.viste.ui.dashboard.CustomerDashboardActivity
import com.tailortwins.viste.ui.dashboard.TailorStudioDashboardActivity

object RoleRouter {

    fun dashboardIntent(context: Context, profile: UserProfile?): Intent {
        val target = when {
            profile != null && profile.isAdmin() -> AdminDashboardActivity::class.java
            profile != null && profile.isCustomer() -> CustomerDashboardActivity::class.java
            else -> TailorStudioDashboardActivity::class.java
        }
        return Intent(context, target).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
        }
    }
}
