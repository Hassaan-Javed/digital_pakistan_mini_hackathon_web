package com.hxh.besafe.ui.rescuer

import android.os.Bundle
import android.text.InputFilter
import android.text.format.DateUtils
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import androidx.fragment.app.Fragment
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.navigation.fragment.findNavController
import com.google.android.material.card.MaterialCardView
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.snackbar.Snackbar
import com.hxh.besafe.MainActivity
import com.hxh.besafe.R
import com.hxh.besafe.data.model.Incident
import com.hxh.besafe.data.model.IncidentLevel
import com.hxh.besafe.databinding.FragmentIncidentDetailBinding
import com.hxh.besafe.databinding.FragmentIncidentsBinding
import com.hxh.besafe.databinding.FragmentRescuerMapBinding
import com.hxh.besafe.databinding.FragmentRescuerSettingsBinding
import com.hxh.besafe.service.AlertSoundService
import com.hxh.besafe.ui.common.IncidentCardView
import com.hxh.besafe.ui.common.UiHelpers
import com.hxh.besafe.util.PhoneUtils
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.Style

class RescuerMapFragment : Fragment() {
    private var _binding: FragmentRescuerMapBinding? = null
    private val binding get() = _binding!!
    private var mapLibreMap: MapLibreMap? = null
    private var mapStyle: Style? = null
    private var latestIncidents: List<Incident> = emptyList()

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = FragmentRescuerMapBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        val c = (requireActivity() as MainActivity).appContainer
        binding.mapView.onCreate(savedInstanceState)
        binding.mapView.getMapAsync { map ->
            mapLibreMap = map
            map.setStyle(UiHelpers.OPEN_FREE_MAP_STYLE) { style ->
                mapStyle = style
                if (_binding != null) {
                    UiHelpers.renderIncidentMarkers(map, style, latestIncidents)
                }
            }
        }

        binding.cardSafeCircle.setOnClickListener { findNavController().navigate(R.id.rescuerSettingsFragment) }

        val card = binding.selectedIncidentCard
        card.onCardClick = { inc ->
            findNavController().navigate(
                R.id.incidentDetailFragment,
                Bundle().apply { putString("incidentId", inc.id) },
            )
        }
        card.onCallClick = { inc -> UiHelpers.dialNumber(requireContext(), inc.victimPhone) }
        card.onNavigateClick = { inc ->
            if (inc.hasLocation) UiHelpers.navigateTo(requireContext(), inc.latitude!!, inc.longitude!!, inc.victimName)
        }
        card.onRespondClick = { inc ->
            val uid = c.authRepository.currentUser.value?.uid ?: "demo_victim_uid"
            c.incidentRepository.acknowledge(inc.id, uid)
            AlertSoundService.stop(requireContext())
            Snackbar.make(binding.root, "Marked as responding", Snackbar.LENGTH_SHORT).show()
        }
        card.onSilenceClick = {
            AlertSoundService.stop(requireContext())
        }

        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                val uid = c.authRepository.currentUser.value?.uid ?: "demo_victim_uid"
                launch {
                    c.incidentRepository.observeActiveForRescuer(uid).collect { list ->
                        latestIncidents = list
                        binding.chipLiveCount.text = resources.getQuantityString(R.plurals.incidents_live, list.size, list.size)
                        binding.tvRescuerSub.text = if (list.isEmpty()) {
                            getString(R.string.rescuer_no_alerts_sub)
                        } else {
                            resources.getQuantityString(R.plurals.friends_in_circle_need_help, list.size, list.size)
                        }

                        val top = list.firstOrNull()
                        if (top != null) {
                            binding.selectedIncidentCard.visibility = View.VISIBLE
                            binding.cardNoAlerts.visibility = View.GONE
                            binding.selectedIncidentCard.bind(top, uid)
                            binding.chipMapLocation.text = if (top.hasLocation) {
                                "%.4f, %.4f".format(top.latitude, top.longitude)
                            } else {
                                getString(R.string.locating)
                            }
                        } else {
                            binding.selectedIncidentCard.visibility = View.GONE
                            binding.cardNoAlerts.visibility = View.VISIBLE
                            binding.chipMapLocation.text = "No active pin"
                            binding.chipMapTimer.text = "00:00:00"
                        }

                        val m = mapLibreMap
                        val s = mapStyle
                        if (m != null && s != null) {
                            UiHelpers.renderIncidentMarkers(m, s, list, top)
                        }
                    }
                }
                launch {
                    c.linkRepository.observePeopleIProtect(uid).collect { protected ->
                        val activeUids = latestIncidents.map { it.victimUid }.toSet()
                        val safeCount = protected.count { it.victimUid !in activeUids }
                        binding.tvSafeCircle.text = resources.getQuantityString(R.plurals.friends_safe, safeCount, safeCount)
                    }
                }
                // Live elapsed timer tick for floating map pill
                launch {
                    while (true) {
                        val top = latestIncidents.firstOrNull()
                        if (top != null && top.createdAtMs > 0L) {
                            binding.chipMapTimer.text = PhoneUtils.formatElapsed(System.currentTimeMillis() - top.createdAtMs)
                        }
                        delay(1_000L)
                    }
                }
            }
        }
    }

    override fun onStart() { super.onStart(); _binding?.mapView?.onStart() }
    override fun onResume() { super.onResume(); _binding?.mapView?.onResume() }
    override fun onPause() { _binding?.mapView?.onPause(); super.onPause() }
    override fun onStop() { _binding?.mapView?.onStop(); super.onStop() }
    override fun onLowMemory() { super.onLowMemory(); _binding?.mapView?.onLowMemory() }
    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        _binding?.mapView?.onSaveInstanceState(outState)
    }
    override fun onDestroyView() {
        _binding?.mapView?.onDestroy()
        mapLibreMap = null
        mapStyle = null
        super.onDestroyView()
        _binding = null
    }
}

class IncidentsFragment : Fragment() {
    private var _binding: FragmentIncidentsBinding? = null
    private val binding get() = _binding!!

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = FragmentIncidentsBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        val c = (requireActivity() as MainActivity).appContainer
        val uid = c.authRepository.currentUser.value?.uid ?: "demo_victim_uid"

        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch {
                    c.statusRepository.observeLinkedStatuses(uid).collect { statuses ->
                        binding.statusBannersContainer.removeAllViews()
                        val d = resources.displayMetrics.density
                        statuses.forEach { st ->
                            val card = MaterialCardView(requireContext()).apply {
                                layoutParams = LinearLayout.LayoutParams(
                                    ViewGroup.LayoutParams.MATCH_PARENT,
                                    ViewGroup.LayoutParams.WRAP_CONTENT,
                                ).apply { bottomMargin = (8 * d).toInt() }
                                radius = 12 * d
                                strokeWidth = d.toInt()
                                strokeColor = requireContext().getColor(R.color.plum_outline_variant)
                                setCardBackgroundColor(requireContext().getColor(R.color.plum_tertiary_container))
                                cardElevation = 0f
                            }
                            val tv = TextView(requireContext()).apply {
                                val p = (12 * d).toInt()
                                setPadding(p, p, p, p)
                                val rel = if (st.updatedAtMs > 0L) DateUtils.getRelativeTimeSpanString(st.updatedAtMs) else "now"
                                text = "${st.victimName}: \"${st.message}\" ($rel)"
                                setTextColor(requireContext().getColor(R.color.plum_on_tertiary_container))
                            }
                            card.addView(tv)
                            binding.statusBannersContainer.addView(card)
                        }
                    }
                }
                launch {
                    c.incidentRepository.observeActiveForRescuer(uid).collect { list ->
                        binding.tvIncidentsEmpty.visibility = if (list.isEmpty()) View.VISIBLE else View.GONE
                        binding.incidentsListContainer.removeAllViews()
                        val d = resources.displayMetrics.density
                        list.forEach { inc ->
                            val card = IncidentCardView(requireContext()).apply {
                                layoutParams = LinearLayout.LayoutParams(
                                    ViewGroup.LayoutParams.MATCH_PARENT,
                                    ViewGroup.LayoutParams.WRAP_CONTENT,
                                ).apply { bottomMargin = (12 * d).toInt() }
                                bind(inc, uid)
                                onCardClick = {
                                    findNavController().navigate(
                                        R.id.incidentDetailFragment,
                                        Bundle().apply { putString("incidentId", it.id) },
                                    )
                                }
                                onCallClick = { UiHelpers.dialNumber(requireContext(), it.victimPhone) }
                                onNavigateClick = {
                                    if (it.hasLocation) UiHelpers.navigateTo(requireContext(), it.latitude!!, it.longitude!!, it.victimName)
                                }
                                onRespondClick = {
                                    c.incidentRepository.acknowledge(it.id, uid)
                                    AlertSoundService.stop(requireContext())
                                }
                                onSilenceClick = { AlertSoundService.stop(requireContext()) }
                            }
                            binding.incidentsListContainer.addView(card)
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

class IncidentDetailFragment : Fragment() {
    private var _binding: FragmentIncidentDetailBinding? = null
    private val binding get() = _binding!!
    private var mapLibreMap: MapLibreMap? = null
    private var mapStyle: Style? = null
    private var currentIncident: Incident? = null

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = FragmentIncidentDetailBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        val c = (requireActivity() as MainActivity).appContainer
        val incidentId = arguments?.getString("incidentId").orEmpty()
        val uid = c.authRepository.currentUser.value?.uid ?: "demo_victim_uid"

        binding.detailMapView.onCreate(savedInstanceState)
        binding.detailMapView.getMapAsync { map ->
            mapLibreMap = map
            map.setStyle(UiHelpers.OPEN_FREE_MAP_STYLE) { style ->
                mapStyle = style
                currentIncident?.let { inc ->
                    if (_binding != null) UiHelpers.renderIncidentMarkers(map, style, listOf(inc), inc, zoom = 15.0)
                }
            }
        }

        binding.btnDetailResponderMap.setOnClickListener { UiHelpers.openResponderMap(requireContext()) }

        val card = binding.detailIncidentCard
        card.onCallClick = { UiHelpers.dialNumber(requireContext(), it.victimPhone) }
        card.onNavigateClick = {
            if (it.hasLocation) UiHelpers.navigateTo(requireContext(), it.latitude!!, it.longitude!!, it.victimName)
        }
        card.onRespondClick = {
            c.incidentRepository.acknowledge(it.id, uid)
            AlertSoundService.stop(requireContext())
        }
        card.onSilenceClick = { AlertSoundService.stop(requireContext()) }

        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                c.incidentRepository.observeIncident(incidentId).collect { inc ->
                    if (inc == null) return@collect
                    currentIncident = inc
                    binding.detailIncidentCard.bind(inc, uid)
                    val m = mapLibreMap
                    val s = mapStyle
                    if (m != null && s != null) {
                        UiHelpers.renderIncidentMarkers(m, s, listOf(inc), inc, zoom = 15.0)
                    }
                }
            }
        }
    }

    override fun onStart() { super.onStart(); _binding?.detailMapView?.onStart() }
    override fun onResume() { super.onResume(); _binding?.detailMapView?.onResume() }
    override fun onPause() { _binding?.detailMapView?.onPause(); super.onPause() }
    override fun onStop() { _binding?.detailMapView?.onStop(); super.onStop() }
    override fun onLowMemory() { super.onLowMemory(); _binding?.detailMapView?.onLowMemory() }
    override fun onDestroyView() {
        _binding?.detailMapView?.onDestroy()
        mapLibreMap = null
        mapStyle = null
        super.onDestroyView()
        _binding = null
    }
}

class RescuerSettingsFragment : Fragment() {
    private var _binding: FragmentRescuerSettingsBinding? = null
    private val binding get() = _binding!!

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = FragmentRescuerSettingsBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        val main = requireActivity() as MainActivity
        val c = main.appContainer
        val uid = c.authRepository.currentUser.value?.uid ?: "demo_victim_uid"

        binding.etInviteCode.filters = arrayOf(InputFilter.AllCaps(), InputFilter.LengthFilter(6))

        binding.btnLinkCode.setOnClickListener {
            val code = binding.etInviteCode.text?.toString().orEmpty()
            viewLifecycleOwner.lifecycleScope.launch {
                val res = c.linkRepository.linkWithCode(code)
                res.onSuccess { victimName ->
                    binding.etInviteCode.setText("")
                    binding.tilInviteCode.error = null
                    Snackbar.make(binding.root, "Linked to $victimName", Snackbar.LENGTH_SHORT).show()
                }.onFailure { err ->
                    binding.tilInviteCode.error = err.message ?: "Invalid code"
                }
            }
        }

        binding.btnTestSound1.setOnClickListener {
            AlertSoundService.play(requireContext(), IncidentLevel.WARNING, "Sound test", durationMs = 32_000L)
        }
        binding.btnTestSound2.setOnClickListener {
            AlertSoundService.play(requireContext(), IncidentLevel.DANGER, "Sound test", durationMs = 32_000L)
        }
        binding.btnTestSound3.setOnClickListener {
            AlertSoundService.play(requireContext(), IncidentLevel.CATASTROPHE, "Sound test", durationMs = 32_000L)
        }
        binding.btnStopTestSound.setOnClickListener { AlertSoundService.stop(requireContext()) }

        binding.btnOpenResponderMap.setOnClickListener { UiHelpers.openResponderMap(requireContext()) }

        binding.btnRescuerSignOut.setOnClickListener {
            MaterialAlertDialogBuilder(requireContext())
                .setTitle("Sign out?")
                .setPositiveButton("Sign out") { _, _ ->
                    AlertSoundService.stop(requireContext())
                    c.authRepository.signOut()
                    main.onSignedOut()
                }
                .setNegativeButton("Cancel", null)
                .show()
        }

        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                c.linkRepository.observePeopleIProtect(uid).collect { list ->
                    binding.protectedContainer.removeAllViews()
                    if (list.isEmpty()) {
                        binding.protectedContainer.addView(TextView(requireContext()).apply {
                            text = "No linked users yet. Enter a 6-character invite code above."
                            setTextColor(requireContext().getColor(R.color.plum_on_surface_variant))
                        })
                    } else {
                        list.forEach { link ->
                            binding.protectedContainer.addView(TextView(requireContext()).apply {
                                text = "• ${link.victimName}"
                                textSize = 15f
                                setPadding(0, 6, 0, 6)
                                setTextColor(requireContext().getColor(R.color.plum_on_surface))
                            })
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
