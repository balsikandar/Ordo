package com.ordo.takehome

import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import com.ordo.takehome.databinding.ActivityMainBinding
import kotlinx.coroutines.launch

class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding
    lateinit var llm: LlmController
        private set
    private var awaitingStorageGrant = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        llm = LlmController(applicationContext)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)
        setSupportActionBar(binding.toolbar)
        supportActionBar?.setDisplayShowTitleEnabled(false)
        binding.toolbar.setNavigationOnClickListener { onBackPressedDispatcher.onBackPressed() }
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

    override fun onResume() {
        super.onResume()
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

    fun openSweep(prompt: String) = push(SweepFragment.newInstance(prompt), getString(R.string.run_all_title))

    fun openModelTest(id: String) {
        val model = BenchModels.byId(id)
        push(ModelTestFragment.newInstance(id), model.title)
    }

    fun shareLog() {
        startActivity(Intent.createChooser(llm.shareIntent(), getString(R.string.share_log)))
    }

    private fun push(fragment: Fragment, title: String) {
        supportFragmentManager.beginTransaction()
            .replace(R.id.container, fragment)
            .addToBackStack(title)
            .commit()
    }

    private fun syncToolbar() {
        val count = supportFragmentManager.backStackEntryCount
        if (count > 0) {
            binding.toolbar.setNavigationIcon(androidx.appcompat.R.drawable.abc_ic_ab_back_material)
            binding.toolbar.title = supportFragmentManager.getBackStackEntryAt(count - 1).name
        } else {
            binding.toolbar.navigationIcon = null
            binding.toolbar.title = getString(R.string.app_name)
        }
    }

    companion object {
        const val EXTRA_RUN_BENCH20 = "run_bench20"
        const val EXTRA_SHOW_A11Y = "show_a11y"
    }
}

internal fun Fragment.ordo(): MainActivity = requireActivity() as MainActivity
