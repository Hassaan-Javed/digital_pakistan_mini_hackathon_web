package com.hxh.besafe.ui.setup

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.ContactsContract
import android.provider.Settings
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ArrayAdapter
import android.widget.LinearLayout
import android.widget.TextView
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.FileProvider
import androidx.fragment.app.Fragment
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.navigation.fragment.findNavController
import androidx.recyclerview.widget.ItemTouchHelper
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.bottomsheet.BottomSheetDialogFragment
import com.google.android.material.button.MaterialButton
import com.google.android.material.card.MaterialCardView
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.snackbar.Snackbar
import com.hxh.besafe.MainActivity
import com.hxh.besafe.R
import com.hxh.besafe.ble.BleState
import com.hxh.besafe.data.local.ContactJsonCodec
import com.hxh.besafe.data.model.Contact
import com.hxh.besafe.databinding.FragmentContactsBinding
import com.hxh.besafe.databinding.FragmentPairBinding
import com.hxh.besafe.databinding.FragmentPermissionsBinding
import com.hxh.besafe.databinding.FragmentRecordingsBinding
import com.hxh.besafe.databinding.ItemContactRowBinding
import com.hxh.besafe.databinding.SheetAddContactBinding
import com.hxh.besafe.engine.VideoRecorder
import com.hxh.besafe.ui.common.EmblemDrawable
import com.hxh.besafe.util.Permissions
import com.hxh.besafe.util.PhoneUtils
import kotlinx.coroutines.launch
import java.text.DateFormat
import java.util.Collections
import java.util.Date

class PermissionsFragment : Fragment() {
    private var _binding: FragmentPermissionsBinding? = null
    private val binding get() = _binding!!

    private val permLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { renderChecklist() }

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = FragmentPermissionsBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        binding.btnPermissionsDone.setOnClickListener { findNavController().popBackStack() }
        renderChecklist()
    }

    override fun onResume() {
        super.onResume()
        if (_binding != null) renderChecklist()
    }

    private fun renderChecklist() {
        val ctx = requireContext()
        val rows = listOf(
            Triple("Notifications", "Show incoming emergency alerts and Protection Mode status", Permissions.hasNotifications(ctx)) to {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    permLauncher.launch(arrayOf(Manifest.permission.POST_NOTIFICATIONS))
                }
            },
            Triple("Bluetooth", "Connect to your 3-button SafeHands ESP32 wearable", Permissions.hasBluetoothScan(ctx) && Permissions.hasBluetoothConnect(ctx)) to {
                permLauncher.launch(Permissions.bluetoothPermissions())
            },
            Triple("Location", "Share live GPS coordinates during active alerts", Permissions.hasLocation(ctx)) to {
                permLauncher.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
            },
            Triple("Camera & Mic", "Record local video evidence on Danger and Catastrophe", Permissions.hasCamera(ctx) && Permissions.hasMicrophone(ctx)) to {
                permLauncher.launch(arrayOf(Manifest.permission.CAMERA, Manifest.permission.RECORD_AUDIO))
            },
            Triple("Phone & Call Log", "Sequential emergency calling on Catastrophe", Permissions.hasPhonePermissions(ctx)) to {
                permLauncher.launch(arrayOf(Manifest.permission.CALL_PHONE, Manifest.permission.READ_PHONE_STATE, Manifest.permission.READ_CALL_LOG))
            },
            Triple("Full-screen alerts", "Show fake call and alarms over the lock screen", Permissions.canUseFullScreenIntent(ctx)) to {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                    runCatching {
                        startActivity(Intent(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT, Uri.parse("package:${ctx.packageName}")))
                    }
                }
            },
            Triple("Display over other apps", "Allow fake call screen to pop up while in background", Settings.canDrawOverlays(ctx)) to {
                runCatching {
                    startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${ctx.packageName}")))
                }
            },
            Triple("Battery exemption", "Keep Protection Mode alive with screen locked", Permissions.isIgnoringBatteryOptimizations(ctx)) to {
                @SuppressLint("BatteryLife")
                runCatching {
                    startActivity(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:${ctx.packageName}")))
                }
            },
        )

        val grantedCount = rows.count { it.first.third }
        binding.progressReadiness.max = rows.size
        binding.progressReadiness.progress = grantedCount
        binding.tvReadinessSummary.text = "$grantedCount of ${rows.size} permissions ready"

        binding.permissionsContainer.removeAllViews()
        val d = resources.displayMetrics.density
        rows.forEach { (info, action) ->
            val (title, reason, granted) = info
            val card = MaterialCardView(ctx).apply {
                layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                    bottomMargin = (10 * d).toInt()
                }
                radius = 16 * d
                strokeWidth = d.toInt()
                strokeColor = ctx.getColor(R.color.plum_outline_variant)
                setCardBackgroundColor(ctx.getColor(R.color.plum_surface_container_lowest))
                cardElevation = 0f
            }
            val row = LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = android.view.Gravity.CENTER_VERTICAL
                val p = (14 * d).toInt()
                setPadding(p, p, p, p)
            }
            val col = LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                    marginEnd = (10 * d).toInt()
                }
            }
            col.addView(TextView(ctx).apply {
                text = title
                setTextAppearance(com.google.android.material.R.style.TextAppearance_Material3_TitleSmall)
                setTextColor(ctx.getColor(R.color.plum_on_surface))
            })
            col.addView(TextView(ctx).apply {
                text = reason
                setTextAppearance(com.google.android.material.R.style.TextAppearance_Material3_BodySmall)
                setTextColor(ctx.getColor(R.color.plum_on_surface_variant))
            })
            val btn = MaterialButton(ctx).apply {
                text = if (granted) "Ready ✓" else "Grant"
                isEnabled = !granted
                backgroundTintList = android.content.res.ColorStateList.valueOf(
                    ctx.getColor(if (granted) R.color.plum_surface_container else R.color.plum_secondary_container)
                )
                setTextColor(ctx.getColor(R.color.plum_on_secondary_container))
                cornerRadius = (12 * d).toInt()
                setOnClickListener { action() }
            }
            row.addView(col); row.addView(btn); card.addView(row)
            binding.permissionsContainer.addView(card)
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}

class AddContactBottomSheet : BottomSheetDialogFragment() {
    private var _binding: SheetAddContactBinding? = null
    private val binding get() = _binding!!

    private val pickLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { res ->
        if (res.resultCode != Activity.RESULT_OK) return@registerForActivityResult
        val uri = res.data?.data ?: return@registerForActivityResult
        val proj = arrayOf(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME, ContactsContract.CommonDataKinds.Phone.NUMBER)
        requireContext().contentResolver.query(uri, proj, null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) {
                binding.etContactName.setText(cursor.getString(0).orEmpty())
                binding.etContactPhone.setText(cursor.getString(1).orEmpty())
            }
        }
    }

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = SheetAddContactBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        val relations = listOf("Sister", "Brother", "Mother", "Father", "Roommate", "Friend")
        binding.actRelation.setAdapter(ArrayAdapter(requireContext(), android.R.layout.simple_dropdown_item_1line, relations))

        binding.btnPickContact.setOnClickListener {
            val intent = Intent(Intent.ACTION_PICK, ContactsContract.CommonDataKinds.Phone.CONTENT_URI)
            runCatching { pickLauncher.launch(intent) }
        }

        binding.btnSaveContact.setOnClickListener {
            val name = binding.etContactName.text?.toString()?.trim().orEmpty()
            val rawPhone = binding.etContactPhone.text?.toString()?.trim().orEmpty()
            val relation = binding.actRelation.text?.toString()?.trim().orEmpty().ifBlank { "Friend" }
            if (name.isBlank()) {
                binding.tilContactName.error = "Enter a name"
                return@setOnClickListener
            }
            binding.tilContactName.error = null
            if (rawPhone.isBlank()) {
                binding.tilContactPhone.error = "Enter a phone number"
                return@setOnClickListener
            }
            if (PhoneUtils.isBlockedEmergencyNumber(rawPhone, requireContext())) {
                binding.tilContactPhone.error = "Real emergency numbers are blocked in SafeHands MVP"
                return@setOnClickListener
            }
            binding.tilContactPhone.error = null
            val normalized = PhoneUtils.normalizeToE164(rawPhone, "PK")
            val store = (requireActivity() as MainActivity).appContainer.contactStore
            viewLifecycleOwner.lifecycleScope.launch {
                val ok = store.add(name, normalized, relation)
                if (!ok) {
                    binding.tilContactPhone.error = "Maximum 5 trusted friends allowed"
                } else {
                    dismiss()
                }
            }
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}

class ContactsFragment : Fragment() {
    private var _binding: FragmentContactsBinding? = null
    private val binding get() = _binding!!
    private var currentList: MutableList<Contact> = mutableListOf()

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = FragmentContactsBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        val store = (requireActivity() as MainActivity).appContainer.contactStore
        val adapter = ContactsAdapter(currentList)
        binding.rvContacts.layoutManager = LinearLayoutManager(requireContext())
        binding.rvContacts.adapter = adapter

        val touchHelper = ItemTouchHelper(object : ItemTouchHelper.SimpleCallback(
            ItemTouchHelper.UP or ItemTouchHelper.DOWN,
            ItemTouchHelper.LEFT,
        ) {
            override fun onMove(rv: RecyclerView, vh: RecyclerView.ViewHolder, target: RecyclerView.ViewHolder): Boolean {
                val from = vh.bindingAdapterPosition
                val to = target.bindingAdapterPosition
                Collections.swap(currentList, from, to)
                currentList.forEachIndexed { idx, c -> currentList[idx] = c.copy(order = idx) }
                adapter.notifyItemMoved(from, to)
                return true
            }

            override fun clearView(rv: RecyclerView, vh: RecyclerView.ViewHolder) {
                super.clearView(rv, vh)
                viewLifecycleOwner.lifecycleScope.launch { store.replaceAll(currentList) }
            }

            override fun onSwiped(vh: RecyclerView.ViewHolder, dir: Int) {
                val pos = vh.bindingAdapterPosition
                val removed = currentList.getOrNull(pos) ?: return
                val snapshot = currentList.toList()
                viewLifecycleOwner.lifecycleScope.launch { store.remove(removed.id) }
                Snackbar.make(binding.root, "Removed ${removed.name}", Snackbar.LENGTH_LONG)
                    .setAction("Undo") {
                        viewLifecycleOwner.lifecycleScope.launch { store.replaceAll(snapshot) }
                    }.show()
            }
        })
        touchHelper.attachToRecyclerView(binding.rvContacts)

        binding.fabAddContact.setOnClickListener {
            AddContactBottomSheet().show(childFragmentManager, "add_contact")
        }

        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                store.contacts.collect { list ->
                    currentList.clear()
                    currentList.addAll(list)
                    adapter.notifyDataSetChanged()
                    binding.tvEmptyContacts.visibility = if (list.isEmpty()) View.VISIBLE else View.GONE
                    binding.fabAddContact.visibility = if (list.size >= ContactJsonCodec.MAX_CONTACTS) View.GONE else View.VISIBLE
                }
            }
        }
    }

    private class ContactsAdapter(private val list: List<Contact>) :
        RecyclerView.Adapter<ContactsAdapter.VH>() {
        class VH(val b: ItemContactRowBinding) : RecyclerView.ViewHolder(b.root)

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH =
            VH(ItemContactRowBinding.inflate(LayoutInflater.from(parent.context), parent, false))

        override fun getItemCount(): Int = list.size

        override fun onBindViewHolder(holder: VH, position: Int) {
            val c = list[position]
            holder.b.tvInitials.text = c.initials
            holder.b.tvContactName.text = c.name
            holder.b.tvContactMeta.text = "${c.relation} • ${c.phone}"
            holder.b.chipOrder.text = c.orderLabel
            holder.b.ivDragHandle.visibility = View.VISIBLE
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}

class PairFragment : Fragment() {
    private var _binding: FragmentPairBinding? = null
    private val binding get() = _binding!!

    private val cdmLauncher = registerForActivityResult(
        ActivityResultContracts.StartIntentSenderForResult()
    ) { res ->
        if (res.resultCode != Activity.RESULT_OK) return@registerForActivityResult
        val c = (requireActivity() as MainActivity).appContainer
        val assoc = c.companionPairing.extractAssociation(res.data) ?: return@registerForActivityResult
        val (mac, name, assocId) = assoc
        viewLifecycleOwner.lifecycleScope.launch {
            c.pairedDeviceStore.save(mac, name, assocId)
            c.companionPairing.startObservingPresence(mac)
            c.bleManager.connect(mac, name, autoConnect = false)
            c.settingsStore.setProtectionModeEnabled(true)
            runCatching { com.hxh.besafe.service.ProtectionService.start(requireContext()) }
            Snackbar.make(binding.root, "Paired with $name (Protection active)", Snackbar.LENGTH_SHORT).show()
        }
    }

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = FragmentPairBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        val c = (requireActivity() as MainActivity).appContainer

        binding.btnCdmPair.setOnClickListener {
            c.companionPairing.associate(
                onChooserReady = { sender ->
                    cdmLauncher.launch(IntentSenderRequest.Builder(sender).build())
                },
                onError = { msg ->
                    Snackbar.make(binding.root, msg, Snackbar.LENGTH_LONG).show()
                },
            )
        }

        binding.btnManualScan.setOnClickListener {
            val started = c.manualScanner.startScan()
            if (!started) {
                Snackbar.make(binding.root, "Grant Bluetooth permission & enable Bluetooth", Snackbar.LENGTH_LONG).show()
            }
        }

        binding.btnForgetWearable.setOnClickListener {
            viewLifecycleOwner.lifecycleScope.launch {
                c.pairedDeviceStore.clear()
                c.bleManager.stopMonitoring()
            }
        }

        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch {
                    c.bleManager.state.collect { state ->
                        binding.tvPairState.text = when (state) {
                            BleState.Unpaired -> "Not paired"
                            BleState.BluetoothOff -> "Bluetooth is turned off"
                            is BleState.Disconnected -> "Disconnected: ${state.deviceName}"
                            is BleState.Connecting -> "Connecting to ${state.deviceName}…"
                            is BleState.Connected -> {
                                val bat = state.batteryPct?.let { " • Battery $it%" }.orEmpty()
                                "Connected: ${state.deviceName}$bat"
                            }
                        }
                        binding.btnForgetWearable.visibility =
                            if (state is BleState.Unpaired) View.GONE else View.VISIBLE
                    }
                }
                launch {
                    c.manualScanner.isScanning.collect { scanning ->
                        binding.progressScan.visibility = if (scanning) View.VISIBLE else View.GONE
                    }
                }
                launch {
                    c.manualScanner.devices.collect { list ->
                        binding.scanResultsContainer.removeAllViews()
                        list.forEach { dev ->
                            val btn = MaterialButton(
                                requireContext(), null, com.google.android.material.R.attr.materialButtonOutlinedStyle
                            ).apply {
                                text = "${dev.name}  (${dev.rssi} dBm)"
                                setOnClickListener {
                                    c.manualScanner.stopScan()
                                    viewLifecycleOwner.lifecycleScope.launch {
                                        c.pairedDeviceStore.save(dev.mac, dev.name)
                                        c.bleManager.connect(dev.mac, dev.name, autoConnect = false)
                                        c.settingsStore.setProtectionModeEnabled(true)
                                        runCatching { com.hxh.besafe.service.ProtectionService.start(requireContext()) }
                                    }
                                }
                            }
                            binding.scanResultsContainer.addView(btn)
                        }
                    }
                }
                launch {
                    c.bleManager.lastTestPress.collect { press ->
                        if (press != null) {
                            binding.ivTestEmblem.setImageDrawable(EmblemDrawable(press.level))
                            binding.tvTestResult.text = "Received Level ${press.level.code} (${press.level.shortLabel})"
                        }
                    }
                }
            }
        }
    }

    override fun onDestroyView() {
        (requireActivity() as? MainActivity)?.appContainer?.manualScanner?.stopScan()
        super.onDestroyView()
        _binding = null
    }
}

class RecordingsFragment : Fragment() {
    private var _binding: FragmentRecordingsBinding? = null
    private val binding get() = _binding!!

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = FragmentRecordingsBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        refresh()
    }

    private fun refresh() {
        val ctx = requireContext()
        val list = VideoRecorder.listSavedRecordings(ctx)
        binding.tvRecordingsEmpty.visibility = if (list.isEmpty()) View.VISIBLE else View.GONE
        binding.recordingsContainer.removeAllViews()
        val fmt = DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT)
        val d = resources.displayMetrics.density

        list.forEach { rec ->
            val card = MaterialCardView(ctx).apply {
                layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                    bottomMargin = (10 * d).toInt()
                }
                radius = 16 * d
                strokeWidth = d.toInt()
                strokeColor = ctx.getColor(R.color.plum_outline_variant)
                setCardBackgroundColor(ctx.getColor(R.color.plum_surface_container_lowest))
                cardElevation = 0f
            }
            val row = LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = android.view.Gravity.CENTER_VERTICAL
                val p = (14 * d).toInt()
                setPadding(p, p, p, p)
            }
            val col = LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            }
            val kb = rec.sizeBytes / 1024
            col.addView(TextView(ctx).apply { text = rec.file.name; textSize = 15f; setTextColor(ctx.getColor(R.color.plum_on_surface)) })
            col.addView(TextView(ctx).apply { text = "${fmt.format(Date(rec.lastModifiedMs))} • ${kb} KB"; textSize = 12f; setTextColor(ctx.getColor(R.color.plum_on_surface_variant)) })
            val playBtn = MaterialButton(ctx, null, com.google.android.material.R.attr.borderlessButtonStyle).apply {
                text = "Play"
                setOnClickListener {
                    val uri = FileProvider.getUriForFile(ctx, "${ctx.packageName}.fileprovider", rec.file)
                    val intent = Intent(Intent.ACTION_VIEW).apply {
                        setDataAndType(uri, "video/mp4")
                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    }
                    runCatching { startActivity(intent) }
                }
            }
            val delBtn = MaterialButton(ctx, null, com.google.android.material.R.attr.borderlessButtonStyle).apply {
                text = "Delete"
                setOnClickListener {
                    MaterialAlertDialogBuilder(ctx)
                        .setTitle("Delete recording?")
                        .setMessage("This video is stored only on this phone.")
                        .setPositiveButton("Delete") { _, _ ->
                            rec.file.delete()
                            refresh()
                        }
                        .setNegativeButton("Cancel", null)
                        .show()
                }
            }
            row.addView(col); row.addView(playBtn); row.addView(delBtn); card.addView(row)
            binding.recordingsContainer.addView(card)
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
