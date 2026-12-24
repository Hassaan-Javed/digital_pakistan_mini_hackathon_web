package com.hxh.besafe.ui.victim

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.SystemClock
import android.text.format.DateUtils
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.fragment.app.Fragment
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.navigation.fragment.findNavController
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.button.MaterialButton
import com.google.android.material.card.MaterialCardView
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.snackbar.Snackbar
import com.hxh.besafe.BuildConfig
import com.hxh.besafe.MainActivity
import com.hxh.besafe.R
import com.hxh.besafe.ble.BleState
import com.hxh.besafe.data.model.Contact
import com.hxh.besafe.data.model.Incident
import com.hxh.besafe.data.model.IncidentLevel
import com.hxh.besafe.databinding.FragmentActiveIncidentBinding
import com.hxh.besafe.databinding.FragmentHistoryBinding
import com.hxh.besafe.databinding.FragmentVictimHomeBinding
import com.hxh.besafe.databinding.FragmentVictimSettingsBinding
import com.hxh.besafe.databinding.ItemContactRowBinding
import com.hxh.besafe.engine.CoordinatorState
import com.hxh.besafe.engine.TriggerResult
import com.hxh.besafe.engine.TriggerSource
import com.hxh.besafe.service.ProtectionService
import com.hxh.besafe.ui.common.EmblemDrawable
import com.hxh.besafe.ui.setup.AddContactBottomSheet
import com.hxh.besafe.util.Permissions
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

class VictimHomeFragment : Fragment() {
    private var _binding: FragmentVictimHomeBinding? = null
    private val binding get() = _binding!!
    private var suppressSwitch = false
    private var firstContactName = "contact"
    private var pendingTriggerLevel: IncidentLevel? = null

    private val triggerPermLauncher = registerForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.RequestMultiplePermissions()
    ) {
        val level = pendingTriggerLevel ?: return@registerForActivityResult
        pendingTriggerLevel = null
        dispatchScreenTrigger(level)
    }

    private fun dispatchScreenTrigger(level: IncidentLevel) {
        val c = (requireActivity() as MainActivity).appContainer
        val curr = (c.coordinator.state.value as? CoordinatorState.Active)?.incident?.level
        if (curr != null && level.code <= curr.code) {
            Snackbar.make(binding.root, R.string.lower_level_ignored, Snackbar.LENGTH_SHORT).show()
            return
        }
        val lm = requireContext().getSystemService(android.location.LocationManager::class.java)
        val locationServicesOn = lm?.isLocationEnabled == true
        // Always route through ProtectionService so GPS, fake call, video, and calls run
        // even if the user didn't toggle Protection Mode beforehand.
        if (Permissions.hasLocation(requireContext()) || Permissions.hasBluetoothConnect(requireContext())) {
            ProtectionService.trigger(requireContext(), level)
        } else {
            viewLifecycleOwner.lifecycleScope.launch {
                c.coordinator.onTrigger(level, TriggerSource.Screen)
            }
        }
        val msg = when {
            !Permissions.hasLocation(requireContext()) ->
                "${level.shortLabel} sent (grant Location permission to share GPS)"
            !locationServicesOn ->
                "${level.shortLabel} sent — turn on phone Location/GPS to share coordinates"
            else -> "${level.shortLabel} alert activated"
        }
        Snackbar.make(binding.root, msg, Snackbar.LENGTH_LONG).show()
    }

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = FragmentVictimHomeBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        val main = requireActivity() as MainActivity
        val c = main.appContainer

        // Bind the three tiered level action buttons (1.5 s hold)
        binding.btnLevelWarning.bind(
            IncidentLevel.WARNING,
            getString(R.string.level_1_title),
            getString(R.string.level_1_sub),
            R.drawable.ic_call,
        )
        binding.btnLevelDanger.bind(
            IncidentLevel.DANGER,
            getString(R.string.level_2_title),
            getString(R.string.level_2_sub),
            R.drawable.ic_videocam,
        )
        binding.btnLevelCatastrophe.bind(
            IncidentLevel.CATASTROPHE,
            getString(R.string.level_3_title),
            getString(R.string.level_3_sub),
            R.drawable.ic_emergency_share,
        )

        val triggerHandler: (IncidentLevel) -> Unit = { level ->
            val missing = mutableListOf<String>()
            if (!Permissions.hasLocation(requireContext())) {
                missing += android.Manifest.permission.ACCESS_FINE_LOCATION
                missing += android.Manifest.permission.ACCESS_COARSE_LOCATION
            }
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU &&
                !Permissions.hasNotifications(requireContext())
            ) {
                missing += android.Manifest.permission.POST_NOTIFICATIONS
            }
            if (missing.isNotEmpty()) {
                pendingTriggerLevel = level
                triggerPermLauncher.launch(missing.toTypedArray())
            } else {
                dispatchScreenTrigger(level)
            }
        }
        val cancelHint = {
            Snackbar.make(binding.root, R.string.hold_hint, Snackbar.LENGTH_SHORT).show()
        }
        listOf(binding.btnLevelWarning, binding.btnLevelDanger, binding.btnLevelCatastrophe).forEach { btn ->
            btn.onTriggered = triggerHandler
            btn.onHoldCanceled = cancelHint
        }

        // Protection Mode switch
        binding.switchProtection.setOnCheckedChangeListener { _, isChecked ->
            if (suppressSwitch) return@setOnCheckedChangeListener
            viewLifecycleOwner.lifecycleScope.launch {
                if (isChecked) {
                    val contacts = c.contactStore.contacts.first()
                    if (contacts.isEmpty()) {
                        suppressSwitch = true
                        binding.switchProtection.isChecked = false
                        suppressSwitch = false
                        Snackbar.make(binding.root, R.string.contacts_empty, Snackbar.LENGTH_LONG).show()
                        findNavController().navigate(R.id.contactsFragment)
                        return@launch
                    }
                    if (!Permissions.hasMinimumForProtection(requireContext())) {
                        suppressSwitch = true
                        binding.switchProtection.isChecked = false
                        suppressSwitch = false
                        Snackbar.make(binding.root, "Grant required permissions first", Snackbar.LENGTH_LONG).show()
                        findNavController().navigate(R.id.permissionsFragment)
                        return@launch
                    }
                    c.settingsStore.setProtectionModeEnabled(true)
                    ProtectionService.start(requireContext())
                } else {
                    c.settingsStore.setProtectionModeEnabled(false)
                    ProtectionService.stop(requireContext())
                }
            }
        }

        binding.chipWearable.setOnClickListener { findNavController().navigate(R.id.pairFragment) }
        binding.btnPermissions.setOnClickListener { findNavController().navigate(R.id.permissionsFragment) }
        binding.btnManageContacts.setOnClickListener { findNavController().navigate(R.id.contactsFragment) }
        binding.btnAddFriend.setOnClickListener {
            AddContactBottomSheet().show(childFragmentManager, "add_contact")
        }

        binding.cardActiveBanner.setOnClickListener {
            findNavController().navigate(R.id.activeIncidentFragment)
        }
        binding.btnBannerSafe.holdDurationMs = 3_000L
        binding.btnBannerSafe.setLabel(getString(R.string.btn_hold_safe))
        binding.btnBannerSafe.onConfirmed = {
            viewLifecycleOwner.lifecycleScope.launch {
                if (ProtectionService.isRunning) ProtectionService.resolve(requireContext())
                else c.coordinator.resolveCurrent()
            }
        }
        binding.btnBannerSafe.onCanceled = {
            Snackbar.make(binding.root, R.string.hold_safe_hint, Snackbar.LENGTH_SHORT).show()
        }

        // Live status message chatbox
        binding.statusChatBox.onSendMessage = { message ->
            viewLifecycleOwner.lifecycleScope.launch {
                val user = c.authRepository.currentUser.value
                val uid = user?.uid ?: "demo_victim_uid"
                val name = user?.displayName ?: c.settingsStore.settings.first().demoDisplayName
                val rescuers = c.linkRepository.observeMyRescuers(uid).first().map { it.rescuerUid }
                val activeId = (c.coordinator.state.value as? CoordinatorState.Active)?.incident?.incidentId
                c.statusRepository.sendStatusMessage(uid, name, message, rescuers, activeId)
                Snackbar.make(binding.root, "Status updated for rescuers", Snackbar.LENGTH_SHORT).show()
            }
        }

        // Observe state
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch {
                    c.settingsStore.settings.collect { s ->
                        suppressSwitch = true
                        binding.switchProtection.isChecked = s.protectionModeEnabled || ProtectionService.isRunning
                        suppressSwitch = false
                        binding.tvProtectionStatus.text = if (s.protectionModeEnabled || ProtectionService.isRunning) {
                            getString(R.string.protection_mode_on)
                        } else {
                            getString(R.string.protection_mode_off)
                        }
                    }
                }
                launch {
                    c.bleManager.state.collect { ble ->
                        val (label, icon) = when (ble) {
                            is BleState.Connected -> {
                                val bat = ble.batteryPct?.let { " • $it%" }.orEmpty()
                                "${ble.deviceName}$bat" to R.drawable.ic_bluetooth_connected
                            }
                            is BleState.Connecting -> "Connecting…" to R.drawable.ic_bluetooth
                            BleState.BluetoothOff -> getString(R.string.wearable_bt_off) to R.drawable.ic_bluetooth_disabled
                            is BleState.Disconnected -> getString(R.string.wearable_disconnected) to R.drawable.ic_bluetooth_disabled
                            BleState.Unpaired -> getString(R.string.wearable_unpaired) to R.drawable.ic_bluetooth
                        }
                        binding.chipWearable.text = label
                        binding.chipWearable.setChipIconResource(icon)
                    }
                }
                launch {
                    c.contactStore.contacts.collect { list ->
                        firstContactName = list.firstOrNull()?.name ?: "contact"
                        renderContacts(list)
                    }
                }
                launch {
                    c.coordinator.state.collect { state ->
                        if (state is CoordinatorState.Active) {
                            val inc = state.incident
                            binding.cardActiveBanner.visibility = View.VISIBLE
                            binding.ivBannerEmblem.setImageDrawable(EmblemDrawable(inc.level))
                            when (inc.level) {
                                IncidentLevel.WARNING -> {
                                    binding.tvBannerTitle.text = getString(R.string.banner_warning_title)
                                    binding.tvBannerSub.text = getString(R.string.banner_warning_sub)
                                }
                                IncidentLevel.DANGER -> {
                                    binding.tvBannerTitle.text = getString(R.string.banner_danger_title)
                                    binding.tvBannerSub.text = getString(R.string.banner_danger_sub)
                                }
                                IncidentLevel.CATASTROPHE -> {
                                    binding.tvBannerTitle.text = getString(R.string.banner_catastrophe_title)
                                    binding.tvBannerSub.text = getString(R.string.banner_catastrophe_sub, firstContactName)
                                }
                            }
                            binding.btnLevelWarning.alpha = if (inc.level.code >= 1) 0.55f else 1f
                            binding.btnLevelDanger.alpha = if (inc.level.code >= 2) 0.55f else 1f
                            binding.btnLevelCatastrophe.alpha = if (inc.level.code >= 3) 0.55f else 1f
                        } else {
                            binding.cardActiveBanner.visibility = View.GONE
                            binding.btnLevelWarning.alpha = 1f
                            binding.btnLevelDanger.alpha = 1f
                            binding.btnLevelCatastrophe.alpha = 1f
                        }
                    }
                }
                launch {
                    val uid = c.authRepository.currentUser.value?.uid ?: "demo_victim_uid"
                    c.statusRepository.observeOwnStatus(uid).collect { st ->
                        binding.statusChatBox.showCurrentStatus(
                            message = st?.message.orEmpty(),
                            updatedAtMs = st?.updatedAtMs ?: 0L,
                            hasPendingWrites = st?.hasPendingWrites == true,
                        )
                    }
                }
            }
        }
    }

    private fun renderContacts(list: List<Contact>) {
        binding.tvContactsEmpty.visibility = if (list.isEmpty()) View.VISIBLE else View.GONE
        binding.contactsContainer.removeAllViews()
        val inflater = LayoutInflater.from(requireContext())
        list.forEach { contact ->
            val row = ItemContactRowBinding.inflate(inflater, binding.contactsContainer, false)
            row.tvInitials.text = contact.initials
            row.tvContactName.text = contact.name
            row.tvContactMeta.text = "${contact.relation} • ${contact.phone}"
            row.chipOrder.text = contact.orderLabel
            binding.contactsContainer.addView(row.root)
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}

class ActiveIncidentFragment : Fragment() {
    private var _binding: FragmentActiveIncidentBinding? = null
    private val binding get() = _binding!!

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = FragmentActiveIncidentBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        val main = requireActivity() as MainActivity
        val c = main.appContainer

        binding.btnSafeHold.holdDurationMs = 3_000L
        binding.btnSafeHold.setLabel("Hold 3 s — I am safe")
        binding.btnSafeHold.onConfirmed = {
            viewLifecycleOwner.lifecycleScope.launch {
                if (ProtectionService.isRunning) ProtectionService.resolve(requireContext())
                else c.coordinator.resolveCurrent()
                findNavController().popBackStack()
            }
        }
        binding.btnSafeHold.onCanceled = {
            Snackbar.make(binding.root, R.string.hold_safe_hint, Snackbar.LENGTH_SHORT).show()
        }
        binding.btnStopCalls.setOnClickListener {
            ProtectionService.stopCalls(requireContext())
        }

        binding.activeChatBox.onSendMessage = { message ->
            viewLifecycleOwner.lifecycleScope.launch {
                val user = c.authRepository.currentUser.value
                val uid = user?.uid ?: "demo_victim_uid"
                val name = user?.displayName ?: c.settingsStore.settings.first().demoDisplayName
                val rescuers = c.linkRepository.observeMyRescuers(uid).first().map { it.rescuerUid }
                val activeId = (c.coordinator.state.value as? CoordinatorState.Active)?.incident?.incidentId
                c.statusRepository.sendStatusMessage(uid, name, message, rescuers, activeId)
            }
        }

        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch {
                    c.coordinator.state.collect { state ->
                        if (state is CoordinatorState.Active) {
                            val inc = state.incident
                            binding.ivIncidentEmblem.setImageDrawable(EmblemDrawable(inc.level))
                            binding.tvIncidentLevel.text = inc.level.shortLabel
                            val elapsed = System.currentTimeMillis() - inc.startedAtEpochMs
                            binding.chronometerIncident.base = SystemClock.elapsedRealtime() - elapsed.coerceAtLeast(0L)
                            binding.chronometerIncident.start()
                            binding.tvLocationRow.text = if (inc.lastLat != null && inc.lastLon != null) {
                                "Location: %.4f, %.4f (±%.0fm)".format(inc.lastLat, inc.lastLon, inc.lastAccuracyM ?: 0.0)
                            } else {
                                "Location: acquiring GPS fix…"
                            }
                            binding.tvRecordingRow.text = "Video: ${inc.recordingStatus}"
                            binding.tvCallRow.text = "Calls: ${inc.callStatus}"
                            binding.btnStopCalls.visibility = if (inc.level == IncidentLevel.CATASTROPHE) View.VISIBLE else View.GONE
                            binding.tvAckRow.text = if (inc.ackBy.isEmpty()) {
                                "Rescuers responding: Waiting…"
                            } else {
                                "Rescuers responding: ${inc.ackBy.size} on the way"
                            }
                        } else {
                            binding.chronometerIncident.stop()
                        }
                    }
                }
                launch {
                    val uid = c.authRepository.currentUser.value?.uid ?: "demo_victim_uid"
                    c.statusRepository.observeOwnStatus(uid).collect { st ->
                        binding.activeChatBox.showCurrentStatus(
                            st?.message.orEmpty(),
                            st?.updatedAtMs ?: 0L,
                            st?.hasPendingWrites == true,
                        )
                    }
                }
            }
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}

class HistoryFragment : Fragment() {
    private var _binding: FragmentHistoryBinding? = null
    private val binding get() = _binding!!

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = FragmentHistoryBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        val c = (requireActivity() as MainActivity).appContainer
        binding.rvHistory.layoutManager = LinearLayoutManager(requireContext())

        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                val uid = c.authRepository.currentUser.value?.uid ?: "demo_victim_uid"
                c.incidentRepository.observeVictimHistory(uid).collect { list ->
                    binding.tvHistoryEmpty.visibility = if (list.isEmpty()) View.VISIBLE else View.GONE
                    binding.rvHistory.adapter = HistoryAdapter(list)
                }
            }
        }
    }

    private class HistoryAdapter(private val items: List<Incident>) :
        RecyclerView.Adapter<HistoryAdapter.VH>() {
        class VH(val card: MaterialCardView, val title: TextView, val sub: TextView) :
            RecyclerView.ViewHolder(card)

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
            val ctx = parent.context
            val card = MaterialCardView(ctx).apply {
                layoutParams = RecyclerView.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                ).apply { bottomMargin = (10 * ctx.resources.displayMetrics.density).toInt() }
                radius = 16 * ctx.resources.displayMetrics.density
                strokeWidth = ctx.resources.displayMetrics.density.toInt()
                strokeColor = ctx.getColor(R.color.plum_outline_variant)
                setCardBackgroundColor(ctx.getColor(R.color.plum_surface_container_lowest))
                cardElevation = 0f
            }
            val col = android.widget.LinearLayout(ctx).apply {
                orientation = android.widget.LinearLayout.VERTICAL
                val p = (14 * ctx.resources.displayMetrics.density).toInt()
                setPadding(p, p, p, p)
            }
            val t = TextView(ctx).apply { textSize = 15f; setTextColor(ctx.getColor(R.color.plum_on_surface)) }
            val s = TextView(ctx).apply { textSize = 13f; setTextColor(ctx.getColor(R.color.plum_on_surface_variant)) }
            col.addView(t); col.addView(s); card.addView(col)
            return VH(card, t, s)
        }

        override fun getItemCount(): Int = items.size

        override fun onBindViewHolder(holder: VH, position: Int) {
            val inc = items[position]
            val time = if (inc.createdAtMs > 0L) DateUtils.getRelativeTimeSpanString(inc.createdAtMs) else "Just now"
            holder.title.text = "${inc.incidentLevel.label} • ${inc.status.uppercase()}"
            holder.sub.text = buildString {
                append(time)
                if (inc.statusMessage.isNotBlank()) append(" — \"${inc.statusMessage}\"")
            }
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}

class VictimSettingsFragment : Fragment() {
    private var _binding: FragmentVictimSettingsBinding? = null
    private val binding get() = _binding!!

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = FragmentVictimSettingsBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        val main = requireActivity() as MainActivity
        val c = main.appContainer

        viewLifecycleOwner.lifecycleScope.launch {
            val s = c.settingsStore.settings.first()
            binding.etFakeCaller.setText(s.fakeCallerName)
            binding.etOwnPhone.setText(s.ownPhone)
            binding.etApiBaseUrl.setText(s.apiBaseUrl.ifBlank { BuildConfig.API_BASE_URL })
            binding.switchSharePhone.isChecked = s.sharePhoneWithRescuers
            binding.switchSaveGallery.isChecked = s.saveVideoToGallery

            binding.switchSharePhone.setOnCheckedChangeListener { _, checked ->
                viewLifecycleOwner.lifecycleScope.launch { c.settingsStore.setSharePhone(checked) }
            }
            binding.switchSaveGallery.setOnCheckedChangeListener { _, checked ->
                viewLifecycleOwner.lifecycleScope.launch { c.settingsStore.setSaveVideoToGallery(checked) }
            }
        }

        binding.btnSavePrefs.setOnClickListener {
            viewLifecycleOwner.lifecycleScope.launch {
                c.settingsStore.setFakeCallerName(binding.etFakeCaller.text?.toString().orEmpty())
                c.settingsStore.setOwnPhone(binding.etOwnPhone.text?.toString().orEmpty())
                c.settingsStore.setApiBaseUrl(binding.etApiBaseUrl.text?.toString().orEmpty())
                c.settingsStore.setSharePhone(binding.switchSharePhone.isChecked)
                c.settingsStore.setSaveVideoToGallery(binding.switchSaveGallery.isChecked)
                Snackbar.make(binding.root, "Settings saved", Snackbar.LENGTH_SHORT).show()
            }
        }

        binding.btnCreateInvite.setOnClickListener {
            viewLifecycleOwner.lifecycleScope.launch {
                val res = c.linkRepository.createInviteCode()
                res.onSuccess { (code, expires) ->
                    binding.tvInviteCode.visibility = View.VISIBLE
                    binding.tvInviteCode.text = code
                    val cm = requireContext().getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                    cm.setPrimaryClip(ClipData.newPlainText("SafeHands Invite", code))
                    val share = Intent(Intent.ACTION_SEND).apply {
                        type = "text/plain"
                        putExtra(Intent.EXTRA_TEXT, "Link with me on SafeHands using invite code: $code (expires: $expires)")
                    }
                    startActivity(Intent.createChooser(share, "Share invite code"))
                }.onFailure { err ->
                    Snackbar.make(binding.root, err.message ?: "Could not create invite code", Snackbar.LENGTH_LONG).show()
                }
            }
        }

        binding.btnPairWearable.setOnClickListener { findNavController().navigate(R.id.pairFragment) }
        binding.btnRecordings.setOnClickListener { findNavController().navigate(R.id.recordingsFragment) }
        binding.btnPermissionsSettings.setOnClickListener { findNavController().navigate(R.id.permissionsFragment) }

        if (BuildConfig.DEBUG) {
            binding.cardDebugSim.visibility = View.VISIBLE
            binding.btnSim1.setOnClickListener { c.bleManager.simulateButtonEvent(IncidentLevel.WARNING) }
            binding.btnSim2.setOnClickListener { c.bleManager.simulateButtonEvent(IncidentLevel.DANGER) }
            binding.btnSim3.setOnClickListener { c.bleManager.simulateButtonEvent(IncidentLevel.CATASTROPHE) }
        }

        binding.btnSignOut.setOnClickListener {
            MaterialAlertDialogBuilder(requireContext())
                .setTitle("Sign out?")
                .setMessage("Protection Mode will stop on this device.")
                .setPositiveButton("Sign out") { _, _ ->
                    ProtectionService.stop(requireContext())
                    c.authRepository.signOut()
                    main.onSignedOut()
                }
                .setNegativeButton("Cancel", null)
                .show()
        }

        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                val uid = c.authRepository.currentUser.value?.uid ?: "demo_victim_uid"
                c.linkRepository.observeMyRescuers(uid).collect { list ->
                    binding.rescuersContainer.removeAllViews()
                    if (list.isEmpty()) {
                        binding.rescuersContainer.addView(TextView(requireContext()).apply {
                            text = "No rescuers linked yet. Share an invite code below."
                            setTextColor(requireContext().getColor(R.color.plum_on_surface_variant))
                        })
                    } else {
                        list.forEach { link ->
                            val row = android.widget.LinearLayout(requireContext()).apply {
                                orientation = android.widget.LinearLayout.HORIZONTAL
                                gravity = android.view.Gravity.CENTER_VERTICAL
                                setPadding(0, 6, 0, 6)
                            }
                            row.addView(TextView(requireContext()).apply {
                                layoutParams = android.widget.LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                                text = link.rescuerName
                                setTextColor(requireContext().getColor(R.color.plum_on_surface))
                            })
                            row.addView(MaterialButton(
                                requireContext(), null, com.google.android.material.R.attr.borderlessButtonStyle
                            ).apply {
                                text = "Remove"
                                setOnClickListener { c.linkRepository.removeRescuer(link.linkId) }
                            })
                            binding.rescuersContainer.addView(row)
                        }
                    }
                }
            }
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
