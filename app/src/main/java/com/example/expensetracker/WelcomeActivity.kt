package com.example.expensetracker

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.view.View
import android.widget.EditText
import android.widget.Toast
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import com.google.android.material.button.MaterialButton

class WelcomeActivity : AppCompatActivity() {

    private val googleSignInLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            AuthManager.handleSignInResult(
                context = this,
                data = result.data,
                onSuccess = { user ->
                    UserManager.setFirstTimeCompleted(this)
                    val display = user.displayName ?: "Friend"
                    Toast.makeText(this, "Signed in as $display", Toast.LENGTH_SHORT).show()
                    CloudSyncManager.syncNow(this) { _, _ ->
                        navigateToDashboard()
                    }
                },
                onError = { msg ->
                    Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
                }
            )
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)

        // Check if user has already completed onboarding.
        if (!UserManager.isFirstTime(this)) {
            navigateToDashboard()
            return
        }

        setContentView(R.layout.activity_welcome)
        findViewById<View>(R.id.welcomeRoot).applySystemBarInsets()

        val etWelcomeName = findViewById<EditText>(R.id.etWelcomeName)
        val btnContinue = findViewById<MaterialButton>(R.id.btnWelcomeContinue)
        val btnGoogle = findViewById<MaterialButton>(R.id.btnWelcomeGoogle)

        val savedName = UserManager.getUserName(this)
        if (savedName.isNotEmpty()) {
            etWelcomeName.setText(savedName)
            etWelcomeName.setSelection(savedName.length)
        }

        btnContinue.setOnClickListener {
            val name = etWelcomeName.text.toString().trim()
            if (name.isEmpty()) {
                etWelcomeName.error = "Please enter your name"
                etWelcomeName.requestFocus()
                return@setOnClickListener
            }

            UserManager.saveUserName(this, name)
            UserManager.setFirstTimeCompleted(this)
            Toast.makeText(this, "Welcome, $name!", Toast.LENGTH_SHORT).show()
            navigateToDashboard()
        }

        btnGoogle.setOnClickListener {
            try {
                googleSignInLauncher.launch(AuthManager.signInIntent(this))
            } catch (e: Exception) {
                Toast.makeText(
                    this,
                    e.localizedMessage ?: "Google Sign-In is unavailable on this device",
                    Toast.LENGTH_LONG
                ).show()
            }
        }
    }

    private fun navigateToDashboard() {
        val intent = Intent(this, MainActivity::class.java)
        intent.flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
        startActivity(intent)
        finish()
    }
}
