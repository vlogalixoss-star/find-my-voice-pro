package com.example.ui.screens

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.Button
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.unit.dp
import com.google.firebase.Firebase
import com.google.firebase.auth.UserProfileChangeRequest
import com.google.firebase.auth.auth
import java.util.Locale

@Composable
fun UsernameAuthDialog(
    onDismiss: () -> Unit,
    onAuthenticated: () -> Unit
) {
    var isRegister by remember { mutableStateOf(false) }
    var username by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        title = { Text(if (isRegister) "إنشاء حساب جديد" else "تسجيل الدخول") },
        text = {
            Column {
                Text("اسم المستخدم: 3–20 حرفاً أو رقماً أو (_) أو (.)، وكلمة السر: 6 أحرف على الأقل.")
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    value = username,
                    onValueChange = { username = it.trim().take(20); error = null },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("اسم المستخدم") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Ascii)
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it; error = null },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("كلمة السر") },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password)
                )
                error?.let {
                    Spacer(Modifier.height(8.dp))
                    Text(it, color = androidx.compose.material3.MaterialTheme.colorScheme.error)
                }
                Spacer(Modifier.height(6.dp))
                Text("احتفظ بكلمة السر جيداً؛ لا يُطلب بريد إلكتروني ولا تتوفر استعادة كلمة السر عبر البريد.")
                TextButton(
                    onClick = { isRegister = !isRegister; error = null },
                    enabled = !busy
                ) {
                    Text(if (isRegister) "لدي حساب بالفعل — تسجيل الدخول" else "ليس لدي حساب — إنشاء حساب")
                }
            }
        },
        confirmButton = {
            Button(
                enabled = !busy && username.matches(Regex("[A-Za-z0-9_.]{3,20}")) && password.length >= 6,
                onClick = {
                    busy = true
                    error = null
                    val normalized = username.lowercase(Locale.ROOT)
                    val syntheticEmail = "$normalized@findmyvoice.invalid"
                    val auth = Firebase.auth
                    val task = if (isRegister) {
                        auth.createUserWithEmailAndPassword(syntheticEmail, password)
                    } else {
                        auth.signInWithEmailAndPassword(syntheticEmail, password)
                    }
                    task.addOnCompleteListener { result ->
                        if (!result.isSuccessful) {
                            busy = false
                            error = when {
                                result.exception?.message?.contains("already in use", true) == true ->
                                    "اسم المستخدم مستخدم بالفعل."
                                result.exception?.message?.contains("no user record", true) == true ->
                                    "اسم المستخدم أو كلمة السر غير صحيحة."
                                else -> result.exception?.localizedMessage ?: "تعذر إتمام العملية. تحقق من الاتصال وإعدادات Firebase."
                            }
                        } else {
                            val user = auth.currentUser
                            if (isRegister && user != null) {
                                val profile = UserProfileChangeRequest.Builder()
                                    .setDisplayName(normalized)
                                    .build()
                                user.updateProfile(profile).addOnCompleteListener {
                                    busy = false
                                    onAuthenticated()
                                    onDismiss()
                                }
                            } else {
                                busy = false
                                onAuthenticated()
                                onDismiss()
                            }
                        }
                    }
                }
            ) {
                if (busy) CircularProgressIndicator()
                else Text(if (isRegister) "إنشاء الحساب" else "دخول")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !busy) { Text("إلغاء") }
        }
    )
}
