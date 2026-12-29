package com.example.auth
import android.content.Context
import android.util.Log
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.GetCredentialException
import androidx.credentials.exceptions.NoCredentialException
import com.example.R
import com.google.android.libraries.identity.googleid.GetGoogleIdOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseAuthException
import com.google.firebase.auth.FirebaseAuthInvalidCredentialsException
import com.google.firebase.auth.FirebaseAuthInvalidUserException
import com.google.firebase.auth.GoogleAuthProvider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
fun onGoogleSignInClicked(context: Context, credentialManager: CredentialManager, scope: CoroutineScope, onAuthSuccess: () -> Unit, onAuthError: (String) -> Unit, onAuthCancelled: () -> Unit) {
 val googleIdOption = GetGoogleIdOption.Builder().setServerClientId(context.getString(R.string.default_web_client_id)).setFilterByAuthorizedAccounts(false).setAutoSelectEnabled(false).build()
 val request = GetCredentialRequest.Builder().addCredentialOption(googleIdOption).build()
 scope.launch {
  try {
   val result = credentialManager.getCredential(context, request)
   val credential = result.credential
   if (credential is CustomCredential && credential.type == GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) {
    val googleIdTokenCredential = GoogleIdTokenCredential.createFrom(credential.data)
    val firebaseCredential = GoogleAuthProvider.getCredential(googleIdTokenCredential.idToken, null)
    withContext(Dispatchers.IO) { FirebaseAuth.getInstance().signInWithCredential(firebaseCredential).await() }
    onAuthSuccess()
   } else { onAuthError("Google login nahi ho saka. Dobara koshish karein.") }
  } catch (e: GetCredentialCancellationException) { onAuthCancelled() }
  catch (e: NoCredentialException) { Log.w("GoogleAuth", "No credential", e); onAuthError("Is phone par koi Google account nahi mila. Pehle phone Settings me Google account add karein.") }
  catch (e: GetCredentialException) { Log.e("GoogleAuth", "Credential error", e); onAuthError("Google login nahi ho saka. Internet check karke dobara koshish karein.") }
  catch (e: Exception) { Log.e("GoogleAuth", "Google sign-in error", e); onAuthError(mapPasswordResetErrorToHindi(e)) }
 }
}
fun mapPasswordResetErrorToHindi(error: Throwable): String {
 val msg = error.message.orEmpty()
 if (msg.contains("network", true) || msg.contains("Unable to resolve host", true)) return "Internet nahi hai. Connection check karke dobara koshish karein."
 return when (error) {
  is FirebaseAuthInvalidUserException -> "Is email ka account abhi bana nahi hai. Pehle 'Google se login' karke ek baar login karo, phir password banao."
  is FirebaseAuthInvalidCredentialsException -> "Is email ka account abhi bana nahi hai. Pehle 'Google se login' karke ek baar login karo, phir password banao."
  is FirebaseAuthException -> when (error.errorCode) {
   "ERROR_USER_NOT_FOUND", "ERROR_INVALID_CREDENTIAL" -> "Is email ka account abhi bana nahi hai. Pehle 'Google se login' karke ek baar login karo, phir password banao."
   "ERROR_INVALID_EMAIL" -> "Email sahi nahi hai. Sahi email dalein."
   "ERROR_TOO_MANY_REQUESTS", "ERROR_TOO_MANY_ATTEMPTS_TRY_LATER" -> "Bahut zyada koshish ho gayi. Kuch der baad dobara koshish karein."
   "ERROR_USER_DISABLED" -> "Ye account band hai. Google se login karke dekho."
   "ERROR_OPERATION_NOT_ALLOWED" -> "Password reset abhi chalu nahi hai. Google se login karo."
   else -> "Reset email nahi bheja ja saka, dobara koshish karein. Google se login karke bhi password bana sakte hain."
  }
  else -> "Reset email nahi bheja ja saka, dobara koshish karein. Google se login karke bhi password bana sakte hain."
 }
}
