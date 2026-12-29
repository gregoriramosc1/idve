package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Email
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockReset
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.firebase.AuthValidation
import com.example.data.firebase.PasswordStrength
import com.example.data.legal.LegalPolicyType
import com.example.ui.components.IdgitalIsotipo
import com.example.ui.i18n.*
import com.example.ui.theme.AlertCrimson
import com.example.ui.theme.IdgitalNavy
import com.example.ui.theme.IdgitalSlate
import com.example.ui.theme.VerifiedEmerald
import com.example.ui.theme.WarningAmber

@Composable
internal fun AuthErrorBanner(message: String) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("auth_error_banner"),
        shape = RoundedCornerShape(14.dp),
        color = AlertCrimson.copy(alpha = 0.08f),
        border = BorderStroke(1.dp, AlertCrimson.copy(alpha = 0.28f))
    ) {
        Text(
            text = message,
            style = MaterialTheme.typography.bodySmall,
            color = AlertCrimson,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(12.dp)
        )
    }
}

@Composable
internal fun AuthTopBar(
    title: String,
    onBack: () -> Unit
) {
    val strings = LocalAppStrings.current
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        IconButton(
            onClick = onBack,
            modifier = Modifier.testTag("auth_back_button")
        ) {
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                contentDescription = strings.cancel,
                tint = IdgitalNavy
            )
        }
        IdgitalIsotipo(size = 34.dp)
        Spacer(Modifier.width(4.dp))
        Text(
            text = title,
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold,
            color = IdgitalNavy
        )
    }
}

@Composable
internal fun PasswordInputField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    testTag: String,
    isError: Boolean = false,
    supportingText: String? = null,
    modifier: Modifier = Modifier
) {
    val strings = LocalAppStrings.current
    var visible by remember { mutableStateOf(false) }

    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(label) },
        leadingIcon = {
            Icon(Icons.Rounded.Lock, contentDescription = null, tint = IdgitalSlate)
        },
        trailingIcon = {
            IconButton(onClick = { visible = !visible }) {
                Icon(
                    imageVector = if (visible) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                    contentDescription = if (visible) strings.hidePasswordDesc else strings.showPasswordDesc,
                    tint = IdgitalSlate
                )
            }
        },
        visualTransformation = if (visible) VisualTransformation.None else PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
        singleLine = true,
        isError = isError,
        supportingText = supportingText?.let { msg -> { Text(msg) } },
        shape = RoundedCornerShape(14.dp),
        modifier = modifier
            .fillMaxWidth()
            .testTag(testTag)
    )
}

@Composable
internal fun PasswordStrengthMeter(password: String) {
    val strings = LocalAppStrings.current
    val strength = remember(password) { AuthValidation.evaluatePasswordStrength(password) }
    val (filledCount, color, label) = when (strength) {
        PasswordStrength.WEAK -> Triple(1, AlertCrimson, strings.passwordStrengthWeak)
        PasswordStrength.FAIR -> Triple(2, WarningAmber, strings.passwordStrengthFair)
        PasswordStrength.STRONG -> Triple(3, VerifiedEmerald, strings.passwordStrengthStrong)
    }

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            repeat(3) { idx ->
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(4.dp)
                        .clip(CircleShape)
                        .background(if (idx < filledCount) color else Color(0xFFE2E8F0))
                )
            }
            Spacer(Modifier.width(4.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.SemiBold,
                color = color
            )
        }
    }
}

@Composable
internal fun GoogleAuthActionButton(
    label: String,
    loading: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
    outlined: Boolean = false,
    modifier: Modifier = Modifier
) {
    val strings = LocalAppStrings.current
    if (outlined) {
        OutlinedButton(
            onClick = onClick,
            enabled = enabled && !loading,
            modifier = modifier
                .fillMaxWidth()
                .height(50.dp)
                .testTag("google_sign_in_button"),
            shape = RoundedCornerShape(16.dp),
            border = BorderStroke(1.dp, Color(0xFFCBD5E1)),
            colors = ButtonDefaults.outlinedButtonColors(contentColor = IdgitalNavy)
        ) {
            if (loading) {
                CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp, color = IdgitalNavy)
                Spacer(Modifier.width(10.dp))
                Text(strings.signingIn, fontWeight = FontWeight.SemiBold)
            } else {
                Surface(
                    shape = CircleShape,
                    color = IdgitalNavy.copy(alpha = 0.08f),
                    modifier = Modifier.size(24.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Text("G", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = IdgitalNavy)
                    }
                }
                Spacer(Modifier.width(10.dp))
                Text(label, fontWeight = FontWeight.SemiBold)
            }
        }
    } else {
        Button(
            onClick = onClick,
            enabled = enabled && !loading,
            modifier = modifier
                .fillMaxWidth()
                .height(52.dp)
                .testTag("google_sign_in_button"),
            shape = RoundedCornerShape(18.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = IdgitalNavy,
                contentColor = Color.White
            ),
            elevation = ButtonDefaults.buttonElevation(defaultElevation = 4.dp)
        ) {
            if (loading) {
                CircularProgressIndicator(modifier = Modifier.size(22.dp), color = Color.White, strokeWidth = 2.5.dp)
                Spacer(Modifier.width(10.dp))
                Text(strings.signingIn, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
            } else {
                Surface(
                    shape = CircleShape,
                    color = Color.White,
                    modifier = Modifier.size(26.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Text("G", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = IdgitalNavy)
                    }
                }
                Spacer(Modifier.width(12.dp))
                Text(label, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

@Composable
internal fun LoginFormView(
    email: String,
    onEmailChange: (String) -> Unit,
    isLoading: Boolean,
    isGoogleLoading: Boolean = false,
    errorMessage: String?,
    policiesAccepted: Boolean,
    showConsentError: Boolean,
    onPoliciesAcceptedChange: (Boolean) -> Unit,
    onOpenPolicy: (LegalPolicyType) -> Unit,
    onBack: () -> Unit,
    onSubmitLogin: (email: String, password: String) -> Unit,
    onGoogleSignIn: () -> Unit,
    onGoToForgotPassword: () -> Unit,
    onGoToRegister: () -> Unit
) {
    val strings = LocalAppStrings.current
    var password by remember { mutableStateOf("") }
    var localError by remember { mutableStateOf<String?>(null) }

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        AuthTopBar(title = strings.signInTitle, onBack = onBack)

        Text(
            text = strings.signInSubtitle,
            style = MaterialTheme.typography.bodyMedium,
            color = IdgitalSlate
        )

        val currentLocalError = localError
        if (!currentLocalError.isNullOrBlank()) {
            AuthErrorBanner(currentLocalError)
        } else if (!errorMessage.isNullOrBlank()) {
            AuthErrorBanner(errorMessage)
        }

        OutlinedTextField(
            value = email,
            onValueChange = {
                localError = null
                onEmailChange(it)
            },
            label = { Text(strings.emailLabel) },
            leadingIcon = { Icon(Icons.Rounded.Email, contentDescription = null, tint = IdgitalSlate) },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
            singleLine = true,
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("login_email_input")
        )

        PasswordInputField(
            value = password,
            onValueChange = {
                localError = null
                password = it
            },
            label = strings.passwordLabel,
            testTag = "login_password_input"
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.End
        ) {
            TextButton(
                onClick = onGoToForgotPassword,
                modifier = Modifier
                    .height(48.dp)
                    .testTag("login_forgot_password_button")
            ) {
                Text(
                    text = strings.forgotPasswordLink,
                    color = IdgitalNavy,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }

        LegalConsentCheckboxRow(
            accepted = policiesAccepted,
            showError = showConsentError,
            onAcceptedChange = onPoliciesAcceptedChange,
            onOpenPolicy = onOpenPolicy
        )

        Button(
            onClick = {
                when {
                    !AuthValidation.isValidEmail(email) -> localError = strings.invalidEmailError
                    password.isBlank() -> localError = strings.requiredFieldError
                    else -> {
                        localError = null
                        onSubmitLogin(email.trim(), password)
                    }
                }
            },
            enabled = !isLoading && !isGoogleLoading,
            modifier = Modifier
                .fillMaxWidth()
                .height(52.dp)
                .testTag("login_submit_button"),
            shape = RoundedCornerShape(16.dp),
            colors = ButtonDefaults.buttonColors(containerColor = IdgitalNavy, contentColor = Color.White)
        ) {
            if (isLoading) {
                CircularProgressIndicator(modifier = Modifier.size(20.dp), color = Color.White, strokeWidth = 2.dp)
                Spacer(Modifier.width(10.dp))
                Text(strings.verifyingLabel, fontWeight = FontWeight.SemiBold)
            } else {
                Text(strings.signInButton, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            HorizontalDivider(modifier = Modifier.weight(1f), color = Color(0xFFE2E8F0))
            Text(strings.orWithEmailDivider, style = MaterialTheme.typography.labelSmall, color = IdgitalSlate)
            HorizontalDivider(modifier = Modifier.weight(1f), color = Color(0xFFE2E8F0))
        }

        GoogleAuthActionButton(
            label = strings.continueWithGoogle,
            loading = isGoogleLoading,
            enabled = !isLoading && !isGoogleLoading,
            outlined = true,
            onClick = onGoogleSignIn
        )

        TextButton(
            onClick = onGoToRegister,
            modifier = Modifier
                .align(Alignment.CenterHorizontally)
                .height(48.dp)
                .testTag("login_go_to_register_button")
        ) {
            Text(
                text = strings.noAccountYet,
                color = IdgitalNavy,
                fontWeight = FontWeight.SemiBold
            )
        }
    }
}

@Composable
internal fun RegisterFormView(
    email: String,
    onEmailChange: (String) -> Unit,
    isLoading: Boolean,
    isGoogleLoading: Boolean = false,
    errorMessage: String?,
    policiesAccepted: Boolean,
    showConsentError: Boolean,
    onPoliciesAcceptedChange: (Boolean) -> Unit,
    onOpenPolicy: (LegalPolicyType) -> Unit,
    onBack: () -> Unit,
    onSubmitRegister: (fullName: String, email: String, password: String) -> Unit,
    onGoogleSignIn: () -> Unit,
    onGoToLogin: () -> Unit
) {
    val strings = LocalAppStrings.current
    var fullName by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var confirmPassword by remember { mutableStateOf("") }
    var localError by remember { mutableStateOf<String?>(null) }

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        AuthTopBar(title = strings.registerTitle, onBack = onBack)

        Text(
            text = strings.registerSubtitle,
            style = MaterialTheme.typography.bodyMedium,
            color = IdgitalSlate
        )

        val currentLocalError = localError
        if (!currentLocalError.isNullOrBlank()) {
            AuthErrorBanner(currentLocalError)
        } else if (!errorMessage.isNullOrBlank()) {
            AuthErrorBanner(errorMessage)
        }

        OutlinedTextField(
            value = fullName,
            onValueChange = {
                localError = null
                fullName = it
            },
            label = { Text(strings.fullNameLabel) },
            leadingIcon = { Icon(Icons.Rounded.Person, contentDescription = null, tint = IdgitalSlate) },
            singleLine = true,
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("register_name_input")
        )

        OutlinedTextField(
            value = email,
            onValueChange = {
                localError = null
                onEmailChange(it)
            },
            label = { Text(strings.emailLabel) },
            leadingIcon = { Icon(Icons.Rounded.Email, contentDescription = null, tint = IdgitalSlate) },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
            singleLine = true,
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("register_email_input")
        )

        PasswordInputField(
            value = password,
            onValueChange = {
                localError = null
                password = it
            },
            label = strings.passwordLabel,
            testTag = "register_password_input",
            supportingText = strings.passwordHint
        )

        if (password.isNotEmpty()) {
            PasswordStrengthMeter(password = password)
        }

        PasswordInputField(
            value = confirmPassword,
            onValueChange = {
                localError = null
                confirmPassword = it
            },
            label = strings.confirmPasswordLabel,
            testTag = "register_confirm_password_input",
            isError = confirmPassword.isNotEmpty() && confirmPassword != password,
            supportingText = if (confirmPassword.isNotEmpty() && confirmPassword != password) {
                strings.passwordMismatchError
            } else null
        )

        LegalConsentCheckboxRow(
            accepted = policiesAccepted,
            showError = showConsentError,
            onAcceptedChange = onPoliciesAcceptedChange,
            onOpenPolicy = onOpenPolicy
        )

        Button(
            onClick = {
                when {
                    fullName.trim().length < 2 -> localError = strings.requiredFieldError
                    !AuthValidation.isValidEmail(email) -> localError = strings.invalidEmailError
                    !AuthValidation.isStrongEnough(password) -> localError = strings.weakPasswordError
                    password != confirmPassword -> localError = strings.passwordMismatchError
                    else -> {
                        localError = null
                        onSubmitRegister(fullName.trim(), email.trim(), password)
                    }
                }
            },
            enabled = !isLoading && !isGoogleLoading,
            modifier = Modifier
                .fillMaxWidth()
                .height(52.dp)
                .testTag("register_submit_button"),
            shape = RoundedCornerShape(16.dp),
            colors = ButtonDefaults.buttonColors(containerColor = IdgitalNavy, contentColor = Color.White)
        ) {
            if (isLoading) {
                CircularProgressIndicator(modifier = Modifier.size(20.dp), color = Color.White, strokeWidth = 2.dp)
                Spacer(Modifier.width(10.dp))
                Text(strings.verifyingLabel, fontWeight = FontWeight.SemiBold)
            } else {
                Text(strings.createAccountButton, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
            }
        }

        GoogleAuthActionButton(
            label = strings.continueWithGoogle,
            loading = isGoogleLoading,
            enabled = !isLoading && !isGoogleLoading,
            outlined = true,
            onClick = onGoogleSignIn
        )

        TextButton(
            onClick = onGoToLogin,
            modifier = Modifier
                .align(Alignment.CenterHorizontally)
                .height(48.dp)
                .testTag("register_go_to_login_button")
        ) {
            Text(
                text = strings.alreadyHaveAccount,
                color = IdgitalNavy,
                fontWeight = FontWeight.SemiBold
            )
        }
    }
}

@Composable
internal fun ForgotPasswordFormView(
    email: String,
    onEmailChange: (String) -> Unit,
    isLoading: Boolean,
    errorMessage: String?,
    resetEmailSent: Boolean,
    onBack: () -> Unit,
    onSubmitReset: (String) -> Unit
) {
    val strings = LocalAppStrings.current
    var localError by remember { mutableStateOf<String?>(null) }

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        AuthTopBar(title = strings.forgotPasswordTitle, onBack = onBack)

        Surface(
            modifier = Modifier
                .size(64.dp)
                .align(Alignment.CenterHorizontally),
            shape = RoundedCornerShape(20.dp),
            color = IdgitalNavy.copy(alpha = 0.08f)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = Icons.Rounded.LockReset,
                    contentDescription = null,
                    tint = IdgitalNavy,
                    modifier = Modifier.size(34.dp)
                )
            }
        }

        Text(
            text = strings.forgotPasswordSubtitle,
            style = MaterialTheme.typography.bodyMedium,
            color = IdgitalSlate,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth()
        )

        if (resetEmailSent) {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("reset_email_sent_card"),
                shape = RoundedCornerShape(16.dp),
                color = VerifiedEmerald.copy(alpha = 0.1f),
                border = BorderStroke(1.dp, VerifiedEmerald.copy(alpha = 0.3f))
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    verticalAlignment = Alignment.Top,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.CheckCircle,
                        contentDescription = null,
                        tint = VerifiedEmerald,
                        modifier = Modifier.size(22.dp)
                    )
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = strings.resetEmailSentTitle,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = IdgitalNavy
                        )
                        Text(
                            text = "${strings.resetEmailSentDesc}\n$email",
                            style = MaterialTheme.typography.bodySmall,
                            color = IdgitalSlate
                        )
                    }
                }
            }
        }

        val currentLocalError = localError
        if (!currentLocalError.isNullOrBlank()) {
            AuthErrorBanner(currentLocalError)
        } else if (!errorMessage.isNullOrBlank()) {
            AuthErrorBanner(errorMessage)
        }

        OutlinedTextField(
            value = email,
            onValueChange = {
                localError = null
                onEmailChange(it)
            },
            label = { Text(strings.emailLabel) },
            leadingIcon = { Icon(Icons.Rounded.Email, contentDescription = null, tint = IdgitalSlate) },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
            singleLine = true,
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("forgot_email_input")
        )

        Button(
            onClick = {
                if (!AuthValidation.isValidEmail(email)) {
                    localError = strings.invalidEmailError
                } else {
                    localError = null
                    onSubmitReset(email.trim())
                }
            },
            enabled = !isLoading,
            modifier = Modifier
                .fillMaxWidth()
                .height(52.dp)
                .testTag("forgot_submit_button"),
            shape = RoundedCornerShape(16.dp),
            colors = ButtonDefaults.buttonColors(containerColor = IdgitalNavy, contentColor = Color.White)
        ) {
            if (isLoading) {
                CircularProgressIndicator(modifier = Modifier.size(20.dp), color = Color.White, strokeWidth = 2.dp)
                Spacer(Modifier.width(10.dp))
                Text(strings.verifyingLabel, fontWeight = FontWeight.SemiBold)
            } else {
                Text(strings.sendResetEmailButton, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}
