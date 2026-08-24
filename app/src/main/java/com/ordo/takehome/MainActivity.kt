package com.ordo.takehome

import android.content.Intent
import android.os.Bundle
import android.os.SystemClock
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AppCompatActivity
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import androidx.appcompat.app.ActionBarDrawerToggle
import androidx.core.view.GravityCompat
import com.ordo.takehome.databinding.ActivityMainBinding
import androidx.drawerlayout.widget.DrawerLayout
import kotlinx.coroutines.launch

class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding
    lateinit var llm: LlmController
        private set
    private var awaitingStorageGrant = false
    private var lastBackPressAt = 0L
    private lateinit var drawerToggle: ActionBarDrawerToggle

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        llm = LlmController(applicationContext)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.drawerLayout)
        setSupportActionBar(binding.toolbar)
        supportActionBar?.setDisplayShowTitleEnabled(false)
        drawerToggle = ActionBarDrawerToggle(
            this,
            binding.drawerLayout,
            binding.toolbar,
            R.string.drawer_open,
            R.string.drawer_close,
        )
        binding.drawerLayout.addDrawerListener(drawerToggle)
        binding.toolbar.setNavigationOnClickListener { onToolbarNavigationClick() }
        onBackPressedDispatcher.addCallback(
            this,
            object : OnBackPressedCallback(true) {
                override fun handleOnBackPressed() {
                    when {
                        supportFragmentManager.backStackEntryCount > 0 ->
                            supportFragmentManager.popBackStack()
                        binding.drawerLayout.isDrawerOpen(GravityCompat.START) ->
                            binding.drawerLayout.closeDrawer(GravityCompat.START)
                        else -> handleHomeBackPress()
                    }
                }
            },
        )
        binding.navigationView.setNavigationItemSelectedListener { item ->
            when (item.itemId) {
                R.id.nav_home -> {
                    popToHome()
                    binding.drawerLayout.closeDrawer(GravityCompat.START)
                    true
                }
                R.id.nav_help -> {
                    binding.drawerLayout.closeDrawer(GravityCompat.START)
                    openHelp()
                    true
                }
                else -> false
            }
        }
        supportFragmentManager.addOnBackStackChangedListener { syncToolbar() }

        if (savedInstanceState == null) {
            supportFragmentManager.beginTransaction()
                .replace(R.id.container, HomeFragment())
                .commit()
            handleLaunchExtras(intent)
        }
        syncToolbar()

        lifecycleScope.launch { llm.initEngine() }
        if (savedInstanceState == null) {
            promptStorageOnLaunch()
        }
    }

    override fun onPause() {
        super.onPause()
        if (::llm.isInitialized) llm.onAppMovedToBackground()
    }

    override fun onResume() {
        super.onResume()
        if (::llm.isInitialized) llm.onAppMovedToForeground()
        if (awaitingStorageGrant && AppPermissions.hasDownloadAccess()) {
            awaitingStorageGrant = false
            Toast.makeText(this, R.string.storage_permission_granted, Toast.LENGTH_SHORT).show()
        }
    }

    fun requestDownloadAccess() {
        if (AppPermissions.hasDownloadAccess()) return
        AppPermissions.showStorageRationale(this, onOpeningSettings = { awaitingStorageGrant = true })
    }

    private fun promptStorageOnLaunch() {
        if (AppPermissions.hasDownloadAccess()) return
        AppPermissions.showStorageRationale(this, onOpeningSettings = { awaitingStorageGrant = true })
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleLaunchExtras(intent)
    }

    override fun onDestroy() {
        llm.destroy()
        super.onDestroy()
    }

    private fun handleLaunchExtras(intent: Intent?) {
        if (intent?.getBooleanExtra(EXTRA_SHOW_A11Y, false) == true) {
            intent.removeExtra(EXTRA_SHOW_A11Y)
            openAssignmentB(showDump = true)
        }
    }

    fun openAssignmentA() = push(AssignmentAFragment(), getString(R.string.part_a_title))

    fun openAssignmentB(showDump: Boolean) {
        val current = supportFragmentManager.findFragmentById(R.id.container)
        if (current is AssignmentBFragment) {
            if (showDump) current.showDumpSheet()
            return
        }
        push(AssignmentBFragment.newInstance(showDump), getString(R.string.part_b_title))
    }

    fun openResults() = push(ResultsFragment(), getString(R.string.results_title))

    fun openHelp() {
        val current = supportFragmentManager.findFragmentById(R.id.container)
        if (current is HelpFragment) return
        push(HelpFragment(), getString(R.string.nav_help))
    }

    fun popToHome() {
        supportFragmentManager.popBackStackImmediate(null, androidx.fragment.app.FragmentManager.POP_BACK_STACK_INCLUSIVE)
        if (supportFragmentManager.findFragmentById(R.id.container) !is HomeFragment) {
            supportFragmentManager.beginTransaction()
                .replace(R.id.container, HomeFragment())
                .commit()
        }
        syncToolbar()
    }

    fun openSweep(prompt: String) = push(SweepFragment.newInstance(prompt), getString(R.string.run_all_title))

    fun openModelTest(id: String) {
        val model = BenchModels.byId(id)
        push(ModelTestFragment.newInstance(id), model.title)
    }

    fun shareLog() {
        startActivity(Intent.createChooser(llm.shareIntent(), getString(R.string.share_log)))
    }

    fun shareLabLog() {
        try {
            startActivity(Intent.createChooser(llm.shareLabIntent(), getString(R.string.lab_share)))
        } catch (t: Throwable) {
            Toast.makeText(this, "Share failed: ${t.message}", Toast.LENGTH_LONG).show()
        }
    }

    private fun push(fragment: Fragment, title: String) {
        supportFragmentManager.beginTransaction()
            .replace(R.id.container, fragment)
            .addToBackStack(title)
            .commit()
    }

    private fun onToolbarNavigationClick() {
        when {
            supportFragmentManager.backStackEntryCount > 0 -> onBackPressedDispatcher.onBackPressed()
            binding.drawerLayout.isDrawerOpen(GravityCompat.START) ->
                binding.drawerLayout.closeDrawer(GravityCompat.START)
            else -> binding.drawerLayout.openDrawer(GravityCompat.START)
        }
    }

    private fun handleHomeBackPress() {
        val now = SystemClock.elapsedRealtime()
        if (now - lastBackPressAt < 2000L) {
            finish()
        } else {
            lastBackPressAt = now
            Toast.makeText(this, R.string.press_back_again, Toast.LENGTH_SHORT).show()
        }
    }

    private fun syncToolbar() {
        val count = supportFragmentManager.backStackEntryCount
        if (count > 0) {
            binding.drawerLayout.setDrawerLockMode(DrawerLayout.LOCK_MODE_LOCKED_CLOSED)
            drawerToggle.isDrawerIndicatorEnabled = false
            binding.toolbar.setNavigationIcon(androidx.appcompat.R.drawable.abc_ic_ab_back_material)
            binding.toolbar.title = supportFragmentManager.getBackStackEntryAt(count - 1).name
        } else {
            binding.drawerLayout.setDrawerLockMode(DrawerLayout.LOCK_MODE_UNLOCKED)
            drawerToggle.isDrawerIndicatorEnabled = true
            drawerToggle.syncState()
            binding.toolbar.title = getString(R.string.app_name)
            val current = supportFragmentManager.findFragmentById(R.id.container)
            binding.navigationView.setCheckedItem(
                if (current is HelpFragment) R.id.nav_help else R.id.nav_home,
            )
        }
    }

    companion object {
        const val EXTRA_RUN_BENCH20 = "run_bench20"
        const val EXTRA_SHOW_A11Y = "show_a11y"
    }
}

internal fun Fragment.ordo(): MainActivity = requireActivity() as MainActivity
