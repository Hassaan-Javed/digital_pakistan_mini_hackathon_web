package com.hxh.besafe

import android.content.Intent
import android.os.Bundle
import android.view.View
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.core.view.updatePadding
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.navigation.NavController
import androidx.navigation.NavOptions
import androidx.navigation.fragment.NavHostFragment
import com.hxh.besafe.data.model.AppRole
import com.hxh.besafe.databinding.ActivityMainBinding
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

class MainActivity : AppCompatActivity() {

    lateinit var binding: ActivityMainBinding
        private set

    private lateinit var navController: NavController
    private var currentRole: AppRole = AppRole.VICTIM
    private var suppressToggleCallback = false

    val appContainer: AppContainer
        get() = (application as BeSafeApp).container

    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen()
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        applyEdgeToEdgeInsets()

        val navHost = supportFragmentManager.findFragmentById(R.id.navHostFragment) as NavHostFragment
        navController = navHost.navController

        setupNavigationChrome()
        observeGlobalBadges()

        lifecycleScope.launch {
            val savedSettings = appContainer.settingsStore.settings.first()
            currentRole = savedSettings.activeRole
            appContainer.authRepository.refreshUser()

            if (appContainer.authRepository.currentUser.value != null) {
                switchToRole(currentRole, persist = false)
                handleDeepLink(intent)
                if (savedSettings.protectionModeEnabled && !com.hxh.besafe.service.ProtectionService.isRunning) {
                    runCatching { com.hxh.besafe.service.ProtectionService.start(this@MainActivity) }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleDeepLink(intent)
    }

    private fun handleDeepLink(intent: Intent?) {
        val incidentId = intent?.getStringExtra(EXTRA_OPEN_INCIDENT_ID) ?: return
        if (incidentId.isBlank()) return
        switchToRole(AppRole.RESCUER, persist = false)
        navController.navigate(
            R.id.incidentDetailFragment,
            Bundle().apply { putString("incidentId", incidentId) },
        )
    }

    private fun applyEdgeToEdgeInsets() {
        ViewCompat.setOnApplyWindowInsetsListener(binding.root) { _, insets ->
            val sys = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            val ime = insets.getInsets(WindowInsetsCompat.Type.ime())
            binding.appBar.updatePadding(top = sys.top)
            binding.bottomNav.updatePadding(bottom = sys.bottom)
            if (ime.bottom > sys.bottom) {
                binding.navHostFragment.updatePadding(bottom = ime.bottom - sys.bottom)
            } else {
                binding.navHostFragment.updatePadding(bottom = 0)
            }
            insets
        }
    }

    private fun setupNavigationChrome() {
        binding.roleToggleGroup.addOnButtonCheckedListener { _, checkedId, isChecked ->
            if (!isChecked || suppressToggleCallback) return@addOnButtonCheckedListener
            val targetRole = if (checkedId == R.id.btnRoleRescuer) AppRole.RESCUER else AppRole.VICTIM
            if (targetRole != currentRole) {
                switchToRole(targetRole, persist = true)
            }
        }

        binding.btnHeaderSettings.setOnClickListener {
            val dest = if (currentRole == AppRole.RESCUER) {
                R.id.rescuerSettingsFragment
            } else {
                R.id.victimSettingsFragment
            }
            navController.navigate(dest)
        }

        binding.bottomNav.setOnItemSelectedListener { item ->
            val opts = NavOptions.Builder()
                .setLaunchSingleTop(true)
                .setPopUpTo(rootDestinationForRole(currentRole), inclusive = false)
                .build()
            runCatching { navController.navigate(item.itemId, null, opts) }
            true
        }

        navController.addOnDestinationChangedListener { _, dest, _ ->
            val isAuth = dest.id == R.id.signInFragment || dest.id == R.id.signUpFragment
            val isDarkIncident = dest.id == R.id.activeIncidentFragment
            val showHeader = !isAuth && !isDarkIncident
            val showBottomNav = !isAuth && !isDarkIncident &&
                dest.id != R.id.incidentDetailFragment &&
                dest.id != R.id.permissionsFragment &&
                dest.id != R.id.contactsFragment &&
                dest.id != R.id.pairFragment &&
                dest.id != R.id.recordingsFragment

            binding.appBar.visibility = if (showHeader) View.VISIBLE else View.GONE
            binding.bottomNav.visibility = if (showBottomNav) View.VISIBLE else View.GONE
            binding.bottomNavDivider.visibility = if (showBottomNav) View.VISIBLE else View.GONE

            WindowInsetsControllerCompat(window, binding.root).isAppearanceLightStatusBars = !isDarkIncident

            if (binding.bottomNav.menu.findItem(dest.id) != null) {
                binding.bottomNav.menu.findItem(dest.id).isChecked = true
            }
        }
    }

    fun onAuthSucceeded() {
        lifecycleScope.launch {
            val savedRole = appContainer.settingsStore.settings.first().activeRole
            switchToRole(savedRole, persist = false)
            appContainer.authRepository.uploadFcmToken()
        }
    }

    fun onSignedOut() {
        val opts = NavOptions.Builder()
            .setPopUpTo(R.id.nav_graph, inclusive = true)
            .build()
        navController.navigate(R.id.signInFragment, null, opts)
    }

    fun switchToRole(role: AppRole, persist: Boolean) {
        currentRole = role
        if (persist) {
            lifecycleScope.launch { appContainer.settingsStore.setActiveRole(role) }
        }

        suppressToggleCallback = true
        binding.roleToggleGroup.check(
            if (role == AppRole.RESCUER) R.id.btnRoleRescuer else R.id.btnRoleVictim
        )
        suppressToggleCallback = false

        binding.bottomNav.menu.clear()
        binding.bottomNav.inflateMenu(
            if (role == AppRole.RESCUER) R.menu.menu_rescuer_nav else R.menu.menu_victim_nav
        )

        val rootDest = rootDestinationForRole(role)
        val opts = NavOptions.Builder()
            .setPopUpTo(R.id.nav_graph, inclusive = true)
            .setLaunchSingleTop(true)
            .build()
        navController.navigate(rootDest, null, opts)
        updateIncidentsBadge(latestActiveCount)
    }

    private fun rootDestinationForRole(role: AppRole): Int =
        if (role == AppRole.RESCUER) R.id.rescuerMapFragment else R.id.victimHomeFragment

    private var latestActiveCount = 0

    private fun observeGlobalBadges() {
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                appContainer.authRepository.currentUser.collect { user ->
                    if (user != null) {
                        appContainer.incidentRepository.observeActiveForRescuer(user.uid).collect { list ->
                            latestActiveCount = list.size
                            updateIncidentsBadge(list.size)
                        }
                    }
                }
            }
        }
    }

    private fun updateIncidentsBadge(count: Int) {
        if (binding.bottomNav.menu.findItem(R.id.incidentsFragment) == null) return
        val badge = binding.bottomNav.getOrCreateBadge(R.id.incidentsFragment)
        badge.isVisible = count > 0
        badge.number = count
    }

    companion object {
        const val EXTRA_OPEN_INCIDENT_ID = "extra_open_incident_id"
    }
}
