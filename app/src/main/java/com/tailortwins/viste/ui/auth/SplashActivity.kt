package com.tailortwins.viste.ui.auth

import android.content.Intent
import com.tailortwins.viste.util.RoleRouter
import android.os.Bundle
import android.view.animation.AlphaAnimation
import androidx.lifecycle.lifecycleScope
import com.tailortwins.viste.data.repository.AuthRepository
import com.tailortwins.viste.databinding.ActivitySplashBinding
import com.tailortwins.viste.ui.common.BaseActivity
import com.tailortwins.viste.ui.dashboard.DashboardActivity
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

class SplashActivity : BaseActivity() {

    private lateinit var binding: ActivitySplashBinding

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivitySplashBinding.inflate(layoutInflater)
        setContentView(binding.root)

        binding.layoutBranding.startAnimation(AlphaAnimation(0f, 1f).apply { duration = 700 })

        lifecycleScope.launch {
            delay(1200)
            if (isFinishing) return@launch
            val authRepo = AuthRepository(this@SplashActivity)
            val intent = if (authRepo.isLoggedIn()) {
                val profile = authRepo.refreshCurrentProfile().getOrNull() ?: authRepo.getCachedProfile()
                RoleRouter.dashboardIntent(this@SplashActivity, profile)
            } else {
                Intent(this@SplashActivity, LoginActivity::class.java)
            }
            startActivity(intent.apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
            })
            finish()
        }
    }
}
