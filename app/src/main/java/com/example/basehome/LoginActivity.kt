package com.example.basehome

import android.content.Intent
import android.os.Bundle
import android.view.View
import android.view.inputmethod.EditorInfo
import android.widget.Button
import android.widget.EditText
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.database.FirebaseDatabase

class LoginActivity : AppCompatActivity() {

    private lateinit var etEmail: EditText
    private lateinit var etPassword: EditText
    private lateinit var btnLogin: Button
    private lateinit var tvError: TextView
    private lateinit var auth: FirebaseAuth

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_login)

        auth = FirebaseAuth.getInstance()

        etEmail = findViewById(R.id.etLoginEmail)
        etPassword = findViewById(R.id.etLoginPassword)
        btnLogin = findViewById(R.id.btnLogin)
        tvError = findViewById(R.id.tvError)

        btnLogin.setOnClickListener { loginUser() }
        etPassword.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_DONE) {
                loginUser()
                true
            } else {
                false
            }
        }
    }

    private fun loginUser() {
        val email = etEmail.text.toString().trim()
        // Пароль не обрезаем: пробелы могут быть частью пароля.
        val password = etPassword.text.toString()

        if (email.isEmpty() || password.isEmpty()) {
            showError(getString(R.string.fill_fields))
            return
        }

        showError(null)
        setLoading(true)

        auth.signInWithEmailAndPassword(email, password)
            .addOnSuccessListener { result ->
                val user = result.user
                if (user != null) {
                    FirebaseDatabase.getInstance().getReference("users")
                        .child(user.uid)
                        .child("email")
                        .setValue(user.email)

                    Toast.makeText(this, R.string.login_success, Toast.LENGTH_SHORT).show()
                    startActivity(Intent(this, MainActivity::class.java))
                    finish()
                } else {
                    setLoading(false)
                    showError(getString(R.string.login_failed))
                }
            }
            .addOnFailureListener {
                setLoading(false)
                showError(getString(R.string.login_failed))
            }
    }

    private fun setLoading(isLoading: Boolean) {
        btnLogin.isEnabled = !isLoading
        btnLogin.text = getString(if (isLoading) R.string.login_loading else R.string.login)
        etEmail.isEnabled = !isLoading
        etPassword.isEnabled = !isLoading
    }

    private fun showError(message: String?) {
        tvError.text = message.orEmpty()
        tvError.visibility = if (message == null) View.GONE else View.VISIBLE
    }
}