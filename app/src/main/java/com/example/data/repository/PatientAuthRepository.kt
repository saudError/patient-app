package com.example.data.repository

import android.app.Activity
import android.content.Context
import android.util.Log
import androidx.credentials.ClearCredentialStateRequest
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import com.example.R
import com.example.data.firebase.OperationType
import com.example.data.firebase.handleFirestoreError
import com.example.data.model.PatientProfile
import com.google.android.libraries.identity.googleid.GetGoogleIdOption
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential.Companion.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL
import com.google.firebase.Firebase
import com.google.firebase.FirebaseException
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.GoogleAuthProvider
import com.google.firebase.auth.PhoneAuthCredential
import com.google.firebase.auth.PhoneAuthOptions
import com.google.firebase.auth.PhoneAuthProvider
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.snapshots
import com.google.firebase.messaging.messaging
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import java.util.concurrent.TimeUnit

sealed interface PhoneOtpEvent {
    data class CodeSent(
        val verificationId: String,
        val resendToken: PhoneAuthProvider.ForceResendingToken
    ) : PhoneOtpEvent

    data class AutoVerified(val user: FirebaseUser) : PhoneOtpEvent
    data class Error(val message: String) : PhoneOtpEvent
}

class PatientAuthRepository(
    private val db: FirebaseFirestore
) {
    constructor(context: Context) : this(
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        )
    )

    private val auth: FirebaseAuth = Firebase.auth

    fun currentUserId(): String? = auth.currentUser?.uid

    private fun requireUserId(): String =
        auth.currentUser?.uid
            ?: throw IllegalStateException("User must be signed in before accessing patient data.")

    fun authStateFlow(): Flow<FirebaseUser?> = callbackFlow {
        trySend(auth.currentUser)
        val listener = FirebaseAuth.AuthStateListener { firebaseAuth ->
            trySend(firebaseAuth.currentUser)
        }
        auth.addAuthStateListener(listener)
        awaitClose { auth.removeAuthStateListener(listener) }
    }

    suspend fun attemptAutoSignIn(context: Context, credentialManager: CredentialManager): Result<FirebaseUser?> {
        val existing = auth.currentUser
        if (existing != null) return Result.success(existing)
        val clientId = runCatching { context.getString(R.string.default_web_client_id) }.getOrNull()
            ?: return Result.success(null)
        if (clientId.isBlank()) return Result.success(null)

        val googleIdOption = GetGoogleIdOption.Builder()
            .setFilterByAuthorizedAccounts(true)
            .setServerClientId(clientId)
            .setAutoSelectEnabled(true)
            .build()
        val request = GetCredentialRequest.Builder()
            .addCredentialOption(googleIdOption)
            .build()

        return try {
            val result = credentialManager.getCredential(context, request)
            val cred = result.credential
            if (cred is CustomCredential && cred.type == TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) {
                val token = GoogleIdTokenCredential.createFrom(cred.data).idToken
                val authResult = auth.signInWithCredential(GoogleAuthProvider.getCredential(token, null)).await()
                Result.success(authResult.user)
            } else {
                Result.success(null)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            Result.success(null)
        }
    }

    suspend fun signInWithGoogle(
        activity: Activity,
        credentialManager: CredentialManager
    ): Result<FirebaseUser> {
        val clientId = try {
            activity.getString(R.string.default_web_client_id)
        } catch (e: Exception) {
            return Result.failure(IllegalStateException("Google Sign-In configuration missing (default_web_client_id)."))
        }
        if (clientId.isBlank()) {
            return Result.failure(IllegalStateException("Google Sign-In client ID is empty."))
        }

        val signInOption = GetSignInWithGoogleOption.Builder(serverClientId = clientId).build()
        val request = GetCredentialRequest.Builder()
            .addCredentialOption(signInOption)
            .build()

        return try {
            val cred = credentialManager.getCredential(activity, request).credential
            if (cred is CustomCredential && cred.type == TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) {
                val token = GoogleIdTokenCredential.createFrom(cred.data).idToken
                val authResult = auth.signInWithCredential(GoogleAuthProvider.getCredential(token, null)).await()
                val user = authResult.user ?: return Result.failure(IllegalStateException("Google sign-in returned no user."))
                ensureBaseAccountIfMissing(user)
                Result.success(user)
            } else {
                Result.failure(IllegalStateException("Unexpected credential type received."))
            }
        } catch (e: GetCredentialCancellationException) {
            Log.w("Auth", "Google Sign-In flow cancelled or dismissed: ${e.message}", e)
            Result.failure(e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e("Auth", "Google Sign-In failed", e)
            Result.failure(e)
        }
    }

    fun sendPhoneOtp(
        activity: Activity,
        formattedPhoneNumber: String,
        resendToken: PhoneAuthProvider.ForceResendingToken? = null,
        onEvent: (PhoneOtpEvent) -> Unit
    ) {
        val callbacks = object : PhoneAuthProvider.OnVerificationStateChangedCallbacks() {
            override fun onVerificationCompleted(credential: PhoneAuthCredential) {
                auth.signInWithCredential(credential)
                    .addOnSuccessListener { res ->
                        val user = res.user
                        if (user != null) {
                            onEvent(PhoneOtpEvent.AutoVerified(user))
                        } else {
                            onEvent(PhoneOtpEvent.Error("Phone sign-in completed without user account."))
                        }
                    }
                    .addOnFailureListener { exc ->
                        onEvent(PhoneOtpEvent.Error(exc.localizedMessage ?: "Phone verification sign-in failed."))
                    }
            }

            override fun onVerificationFailed(e: FirebaseException) {
                Log.w("Auth", "Phone verification failed: ${e.message}", e)
                onEvent(
                    PhoneOtpEvent.Error(
                        e.localizedMessage ?: "Unable to send OTP. Ensure Phone Auth is enabled in Firebase Console."
                    )
                )
            }

            override fun onCodeSent(
                verificationId: String,
                token: PhoneAuthProvider.ForceResendingToken
            ) {
                onEvent(PhoneOtpEvent.CodeSent(verificationId, token))
            }
        }

        val builder = PhoneAuthOptions.newBuilder(auth)
            .setPhoneNumber(formattedPhoneNumber)
            .setTimeout(60L, TimeUnit.SECONDS)
            .setActivity(activity)
            .setCallbacks(callbacks)

        if (resendToken != null) {
            builder.setForceResendingToken(resendToken)
        }

        PhoneAuthProvider.verifyPhoneNumber(builder.build())
    }

    suspend fun verifyPhoneOtp(verificationId: String, otpCode: String): Result<FirebaseUser> {
        return try {
            val credential = PhoneAuthProvider.getCredential(verificationId, otpCode.trim())
            val result = auth.signInWithCredential(credential).await()
            val user = result.user ?: return Result.failure(IllegalStateException("OTP sign-in returned no user."))
            ensureBaseAccountIfMissing(user)
            Result.success(user)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e("Auth", "Phone OTP sign-in failed", e)
            Result.failure(e)
        }
    }

    suspend fun ensureBaseAccountIfMissing(user: FirebaseUser) {
        val uid = user.uid
        val userPath = "users/$uid"
        val patientPath = "patients/$uid"
        try {
            val userDocRef = db.collection("users").document(uid)
            val userSnap = userDocRef.get().await()
            val safeName = user.displayName?.takeIf { it.isNotBlank() }
                ?: user.phoneNumber?.takeIf { it.isNotBlank() }
                ?: "HomeoCare Patient"

            if (!userSnap.exists()) {
                val userPayload = mapOf(
                    "userId" to uid,
                    "role" to "PATIENT",
                    "name" to safeName.take(100),
                    "email" to (user.email ?: "").take(120),
                    "phone" to (user.phoneNumber ?: "").take(24),
                    "photoUrl" to (user.photoUrl?.toString() ?: "").take(1000),
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                userDocRef.set(userPayload).await()
            }

            val patientDocRef = db.collection("patients").document(uid)
            val patientSnap = patientDocRef.get().await()
            if (!patientSnap.exists()) {
                val patientPayload = mapOf(
                    "userId" to uid,
                    "name" to safeName.take(100),
                    "age" to 0,
                    "gender" to "",
                    "phone" to (user.phoneNumber ?: "").take(24),
                    "email" to (user.email ?: "").take(120),
                    "photoUrl" to (user.photoUrl?.toString() ?: "").take(1000),
                    "cityArea" to "",
                    "medicalHistory" to "",
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                patientDocRef.set(patientPayload).await()
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, "$userPath / $patientPath")
        }
    }

    fun observePatientProfile(uid: String): Flow<PatientProfile?> = flow {
        if (uid.isBlank()) {
            emit(null)
            return@flow
        }
        val path = "patients/$uid"
        emitAll(
            db.collection("patients").document(uid)
                .snapshots()
                .map { snapshot ->
                    if (!snapshot.exists()) null
                    else snapshot.toObject(
                        PatientProfile::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val exceptionToLog = firestoreError ?: (error as? Exception)
                    if (exceptionToLog != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(exceptionToLog, OperationType.GET, path)
                    }
                    throw error
                }
        )
    }

    suspend fun savePatientRegistration(
        name: String,
        age: Int,
        gender: String,
        phone: String,
        email: String,
        photoUrl: String,
        cityArea: String,
        medicalHistory: String
    ): Result<Unit> {
        var path = "patients"
        return try {
            val uid = requireUserId()
            val cleanName = name.trim().take(100)
            require(cleanName.isNotEmpty()) { "Please enter your full name." }
            require(age in 0..120) { "Age must be between 0 and 120." }
            require(gender in listOf("Male", "Female", "Other", "")) { "Invalid gender selection." }

            val userRef = db.collection("users").document(uid)
            val patientRef = db.collection("patients").document(uid)
            path = patientRef.path

            val userSnap = userRef.get().await()
            if (!userSnap.exists()) {
                userRef.set(
                    mapOf(
                        "userId" to uid,
                        "role" to "PATIENT",
                        "name" to cleanName,
                        "email" to email.trim().take(120),
                        "phone" to phone.trim().take(24),
                        "photoUrl" to photoUrl.trim().take(1000),
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            } else {
                userRef.update(
                    mapOf(
                        "name" to cleanName,
                        "email" to email.trim().take(120),
                        "phone" to phone.trim().take(24),
                        "photoUrl" to photoUrl.trim().take(1000),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }

            val patientSnap = patientRef.get().await()
            if (!patientSnap.exists()) {
                patientRef.set(
                    mapOf(
                        "userId" to uid,
                        "name" to cleanName,
                        "age" to age,
                        "gender" to gender,
                        "phone" to phone.trim().take(24),
                        "email" to email.trim().take(120),
                        "photoUrl" to photoUrl.trim().take(1000),
                        "cityArea" to cityArea.trim().take(120),
                        "medicalHistory" to medicalHistory.trim().take(2000),
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            } else {
                patientRef.update(
                    mapOf(
                        "name" to cleanName,
                        "age" to age,
                        "gender" to gender,
                        "phone" to phone.trim().take(24),
                        "email" to email.trim().take(120),
                        "photoUrl" to photoUrl.trim().take(1000),
                        "cityArea" to cityArea.trim().take(120),
                        "medicalHistory" to medicalHistory.trim().take(2000),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    /**
     * Updates ONLY the patient's own dynamic GPS location in /patients/{uid}.
     * NEVER touches /doctors/{doctorId} clinic locations.
     */
    suspend fun updatePatientDynamicLocation(
        latitude: Double,
        longitude: Double,
        cityArea: String? = null
    ): Result<Unit> {
        var path = "patients"
        return try {
            val uid = auth.currentUser?.uid ?: return Result.success(Unit)
            require(latitude in -90.0..90.0 && longitude in -180.0..180.0) {
                "Invalid GPS coordinates"
            }
            val patientRef = db.collection("patients").document(uid)
            path = patientRef.path
            val snap = patientRef.get().await()
            if (!snap.exists()) return Result.success(Unit)

            val payload = mutableMapOf<String, Any>(
                "currentLatitude" to latitude,
                "currentLongitude" to longitude,
                "locationUpdatedAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            if (!cityArea.isNullOrBlank()) {
                payload["cityArea"] = cityArea.trim().take(120)
            }
            patientRef.update(payload).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun syncFcmToken() {
        val uid = auth.currentUser?.uid ?: return
        try {
            val token = Firebase.messaging.token.await()
            if (token.isNotBlank()) {
                val payload = mapOf(
                    "fcmToken" to token.take(512),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                db.collection("users").document(uid).update(payload).await()
                val patientRef = db.collection("patients").document(uid)
                if (patientRef.get().await().exists()) {
                    patientRef.update(payload).await()
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w("HomeoCareFCM", "FCM token sync skipped: ${e.message}")
        }
    }

    suspend fun signOut(credentialManager: CredentialManager) {
        withContext(NonCancellable) {
            try {
                credentialManager.clearCredentialState(ClearCredentialStateRequest())
            } catch (e: Exception) {
                Log.w("Auth", "Failed to clear credential state: ${e.message}")
            } finally {
                auth.signOut()
            }
        }
    }
}
