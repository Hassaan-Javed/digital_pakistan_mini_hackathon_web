package com.hxh.besafe.ui.auth

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import androidx.navigation.fragment.findNavController
import com.google.android.material.snackbar.Snackbar
import com.hxh.besafe.MainActivity
import com.hxh.besafe.R
import com.hxh.besafe.databinding.FragmentSignInBinding
import com.hxh.besafe.databinding.FragmentSignUpBinding
import kotlinx.coroutines.launch

class SignInFragment : Fragment() {
    private var _binding: FragmentSignInBinding? = null
    private val binding get() = _binding!!

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = FragmentSignInBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        val main = requireActivity() as MainActivity
        val auth = main.appContainer.authRepository

        binding.cardCloudNotice.visibility = if (auth.isFirebaseConfigured) View.GONE else View.VISIBLE

        binding.btnSignIn.setOnClickListener {
            val email = binding.etEmail.text?.toString()?.trim().orEmpty()
            val password = binding.etPassword.text?.toString().orEmpty()
            if (email.isBlank() || password.length < 6) {
                binding.tilPassword.error = "Enter email and password (6+ chars)"
                return@setOnClickListener
            }
            binding.tilPassword.error = null
            binding.progressAuth.visibility = View.VISIBLE
            binding.btnSignIn.isEnabled = false
            viewLifecycleOwner.lifecycleScope.launch {
                val res = auth.signIn(email, password)
                binding.progressAuth.visibility = View.GONE
                binding.btnSignIn.isEnabled = true
                res.onSuccess {
                    main.onAuthSucceeded()
                }.onFailure { err ->
                    Snackbar.make(binding.root, err.message ?: "Sign in failed", Snackbar.LENGTH_LONG).show()
                }
            }
        }

        binding.btnGoSignUp.setOnClickListener {
            findNavController().navigate(R.id.signUpFragment)
        }

        binding.btnDemoMode.setOnClickListener {
            auth.continueInDemoMode()
            main.onAuthSucceeded()
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}

class SignUpFragment : Fragment() {
    private var _binding: FragmentSignUpBinding? = null
    private val binding get() = _binding!!

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = FragmentSignUpBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        val main = requireActivity() as MainActivity
        val auth = main.appContainer.authRepository

        binding.btnSignUp.setOnClickListener {
            val name = binding.etName.text?.toString()?.trim().orEmpty()
            val email = binding.etEmail.text?.toString()?.trim().orEmpty()
            val password = binding.etPassword.text?.toString().orEmpty()
            if (name.isBlank() || email.isBlank() || password.length < 6) {
                binding.tilPassword.error = "Complete all fields (password 6+ chars)"
                return@setOnClickListener
            }
            binding.tilPassword.error = null
            binding.progressAuth.visibility = View.VISIBLE
            binding.btnSignUp.isEnabled = false
            viewLifecycleOwner.lifecycleScope.launch {
                val res = auth.signUp(name, email, password)
                binding.progressAuth.visibility = View.GONE
                binding.btnSignUp.isEnabled = true
                res.onSuccess {
                    main.onAuthSucceeded()
                }.onFailure { err ->
                    Snackbar.make(binding.root, err.message ?: "Sign up failed", Snackbar.LENGTH_LONG).show()
                }
            }
        }

        binding.btnBackSignIn.setOnClickListener {
            findNavController().popBackStack()
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
