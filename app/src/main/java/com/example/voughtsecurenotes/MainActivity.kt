package com.example.voughtsecurenotes

import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.fragment.app.FragmentActivity
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import java.text.SimpleDateFormat
import java.util.*
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.room.Room
import com.example.voughtsecurenotes.data.AppDb
import com.example.voughtsecurenotes.repo.NoteRepository
import com.example.voughtsecurenotes.security.BiometricHelper
import com.example.voughtsecurenotes.security.KeyManager
import com.example.voughtsecurenotes.ui.theme.VoughtSecureNotesTheme
import com.example.voughtsecurenotes.vm.NoteViewModel
import com.example.voughtsecurenotes.vm.NoteViewModelFactory
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import android.util.Log

class MainActivity : FragmentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        setContent {
            val activity = this@MainActivity

            // Initialize KeyManager
            val keyManager = remember { KeyManager(applicationContext) }
            
            // Master key will be loaded after biometric authentication
            var masterKey by remember { mutableStateOf<ByteArray?>(null) }

            val db = remember {
                Room.databaseBuilder(
                    applicationContext,
                    AppDb::class.java,
                    "vought_notes.db"
                )
                    .fallbackToDestructiveMigration() // Allows migration from any version by recreating the database
                    .build()
            }

            // Repository and ViewModel will be created after master key is available
            val repo = remember(masterKey) { 
                masterKey?.let { NoteRepository(db.noteDao(), it) }
            }
            val vm: NoteViewModel? = if (repo != null) {
                viewModel(factory = NoteViewModelFactory(repo))
            } else {
                null
            }

            // Lock state - app starts locked
            var unlocked by remember { mutableStateOf(false) }
            var lockMsg by remember { mutableStateOf("Locked. Authenticate to view notes.") }

            // Brute-force protection
            var failCount by remember { mutableIntStateOf(0) }
            var lockoutSeconds by remember { mutableIntStateOf(0) }

            // Lockout countdown
            LaunchedEffect(lockoutSeconds) {
                if (lockoutSeconds > 0) {
                    while (lockoutSeconds > 0) {
                        delay(1000)
                        lockoutSeconds -= 1
                    }
                    lockMsg = "Locked. Authenticate to view notes."
                }
            }

            // Lock app when it goes to background
            DisposableEffect(Unit) {
                val observer = LifecycleEventObserver { _, event ->
                    if (event == Lifecycle.Event.ON_STOP) {
                        unlocked = false
                        masterKey = null // Master key'i memory'den temizle (güvenlik)
                        lockMsg = "Locked (app background). Authenticate to continue."
                    }
                }
                lifecycle.addObserver(observer)
                onDispose { lifecycle.removeObserver(observer) }
            }

            VoughtSecureNotesTheme {
                Scaffold(modifier = Modifier.fillMaxSize()) { innerPadding ->
                    if (!unlocked) {
                        LockScreen(
                            modifier = Modifier.padding(innerPadding),
                            message = buildString {
                                append(lockMsg)
                                if (lockoutSeconds > 0) {
                                    append("\n\nToo many attempts. Wait: $lockoutSeconds s")
                                } else {
                                    append("\n\nFailed attempts: $failCount / 3")
                                }
                            },
                            unlockEnabled = lockoutSeconds == 0,
                            onUnlock = {
                                if (lockoutSeconds > 0) return@LockScreen

                                if (!BiometricHelper.canAuth(activity)) {
                                    val biometricStatus = BiometricHelper.getBiometricStatus(activity)
                                    val statusMessage = when (biometricStatus) {
                                        BiometricHelper.BiometricStatus.NONE_ENROLLED -> 
                                            "Biometric authentication required. Please add fingerprint/face in device settings."
                                        BiometricHelper.BiometricStatus.NO_HARDWARE -> 
                                            "This device doesn't support biometric authentication. Biometric is required to use this app."
                                        BiometricHelper.BiometricStatus.HW_UNAVAILABLE -> 
                                            "Biometric hardware is currently unavailable. Please try again later."
                                        else -> 
                                            "Biometric authentication not available. Biometric is required to use this app."
                                    }
                                    lockMsg = statusMessage
                                    return@LockScreen
                                }

                                BiometricHelper.authenticate(
                                    activity = activity,
                                    onSuccess = {
                                        // Biyometrik doğrulama başarılı oldu, master key'i yükle
                                        // Key unwrap işlemi Android Keystore'da biyometrik gerektirebilir
                                        // Bu yüzden coroutine içinde yapıyoruz
                                        try {
                                            Log.d("MainActivity", "Starting master key loading...")
                                            val loadedKey = keyManager.getOrCreateMasterKey()
                                            
                                            // Validate that loaded key is not null or empty
                                            if (loadedKey == null) {
                                                Log.e("MainActivity", "Loaded master key is NULL")
                                                failCount += 1
                                                lockMsg = "Key loading failed: Master key is null. Please try again."
                                                
                                                if (failCount >= 3) {
                                                    lockoutSeconds = 10
                                                    failCount = 0
                                                    lockMsg = "Locked (rate limit exceeded)."
                                                }
                                                return@authenticate
                                            }
                                            
                                            if (loadedKey.isEmpty()) {
                                                Log.e("MainActivity", "Loaded master key is empty (size: 0)")
                                                failCount += 1
                                                lockMsg = "Key loading failed: Generated key is empty. Please try again."
                                                
                                                if (failCount >= 3) {
                                                    lockoutSeconds = 10
                                                    failCount = 0
                                                    lockMsg = "Locked (rate limit exceeded)."
                                                }
                                                return@authenticate
                                            }
                                            
                                            Log.d("MainActivity", "Master key loaded successfully, length: ${loadedKey.size} bytes")
                                            masterKey = loadedKey
                                            unlocked = true
                                            lockMsg = "Unlocked"
                                            failCount = 0
                                            lockoutSeconds = 0
                                            Log.d("MainActivity", "Master key set successfully, app unlocked")
                                        } catch (e: Exception) {
                                            Log.e("MainActivity", "Key loading error", e)
                                            Log.e("MainActivity", "Exception type: ${e.javaClass.name}")
                                            Log.e("MainActivity", "Exception message: ${e.message}")
                                            Log.e("MainActivity", "Exception cause: ${e.cause}")
                                            e.printStackTrace() // Stack trace'i logla
                                            failCount += 1
                                            val errorMsg = when {
                                                e.message?.contains("UserNotAuthenticated") == true || 
                                                e.message?.contains("Biometric authentication required") == true -> 
                                                    "Biometric authentication required again. Please unlock again."
                                                e.message?.contains("KeyPermanentlyInvalidatedException") == true ->
                                                    "Key invalidated. Please uninstall and reinstall the app."
                                                e.message?.contains("KeyStoreException") == true ->
                                                    "KeyStore error. Please try again."
                                                e.message?.contains("incompatible") == true || 
                                                e.message?.contains("corrupted") == true ->
                                                    "Key incompatible. Generating new key... Please try again."
                                                else -> 
                                                    "Key loading failed: ${e.javaClass.simpleName} - ${e.message}"
                                            }
                                            lockMsg = errorMsg
                                            
                                            if (failCount >= 3) {
                                                lockoutSeconds = 10
                                                failCount = 0
                                                lockMsg = "Locked (rate limit exceeded)."
                                            }
                                        }
                                    },
                                    onFail = { err ->
                                        failCount += 1
                                        lockMsg = "Authentication failed: $err"

                                        if (failCount >= 3) {
                                            lockoutSeconds = 10
                                            failCount = 0
                                            lockMsg = "Locked (rate limit exceeded)."
                                        }
                                    }
                                )
                            }
                        )
                    } else {
                        // Master key yüklenene kadar bekle
                        if (masterKey == null || vm == null) {
                            LockScreen(
                                modifier = Modifier.padding(innerPadding),
                                message = "Loading master key...",
                                unlockEnabled = false,
                                onUnlock = {}
                            )
                        } else {
                            NotesScreen(
                                vm = vm,
                                modifier = Modifier.padding(innerPadding),
                                onLockNow = {
                                    unlocked = false
                                    masterKey = null // Master key'i memory'den temizle
                                    lockMsg = "Locked (manual lock). Authenticate to continue."
                                },
                                activity = activity
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun LockScreen(
    modifier: Modifier = Modifier,
    message: String,
    unlockEnabled: Boolean,
    onUnlock: () -> Unit
) {
    // Pulse animation for lock icon
    val infiniteTransition = rememberInfiniteTransition(label = "pulse")
    val scale by infiniteTransition.animateFloat(
        initialValue = 1f,
        targetValue = 1.1f,
        animationSpec = infiniteRepeatable(
            animation = tween(1000, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "scale"
    )

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(
                        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.3f),
                        MaterialTheme.colorScheme.surface
                    )
                )
            )
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(32.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // Lock Icon with animation
            Card(
                modifier = Modifier
                    .size(120.dp)
                    .shadow(12.dp, RoundedCornerShape(60.dp)),
                shape = RoundedCornerShape(60.dp),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.primaryContainer
                )
            ) {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.Lock,
                        contentDescription = "Locked",
                        modifier = Modifier
                            .size(64.dp)
                            .graphicsLayer {
                                scaleX = scale
                                scaleY = scale
                            },
                        tint = MaterialTheme.colorScheme.primary
                    )
                }
            }

            Spacer(Modifier.height(32.dp))

            // App Title
            Text(
                "🔐 Vought Secure Notes",
                style = MaterialTheme.typography.headlineLarge,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface
            )

            Spacer(Modifier.height(16.dp))

            // Security Message Card
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surfaceVariant
                ),
                shape = RoundedCornerShape(16.dp)
            ) {
                Column(
                    modifier = Modifier.padding(20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Icon(
                        imageVector = Icons.Default.Lock,
                        contentDescription = null,
                        modifier = Modifier.size(32.dp),
                        tint = MaterialTheme.colorScheme.primary
                    )
                    Spacer(Modifier.height(12.dp))
                    Text(
                        message,
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center
                    )
                }
            }

            Spacer(Modifier.height(32.dp))

            // Unlock Button
            Button(
                onClick = onUnlock,
                enabled = unlockEnabled,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(56.dp)
                    .shadow(8.dp, RoundedCornerShape(16.dp)),
                shape = RoundedCornerShape(16.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary
                )
            ) {
                Icon(
                    imageVector = Icons.Default.Lock,
                    contentDescription = null,
                    modifier = Modifier.size(24.dp)
                )
                Spacer(Modifier.width(12.dp))
                Text(
                    "Unlock with Biometric",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
            }

            Spacer(Modifier.height(24.dp))

            // Info Text
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Default.Info,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                    tint = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f)
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    "Your notes are encrypted and secure",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f)
                )
            }
        }
    }
}

@Composable
fun NotesScreen(
    vm: NoteViewModel,
    modifier: Modifier = Modifier,
    onLockNow: () -> Unit,
    activity: FragmentActivity
) {
    var text by remember { mutableStateOf("") }
    val notesWithEncryption by vm.notesWithEncryption.collectAsState()
    
    // Hangi notların çözülmüş olduğunu tutar (note id'leri)
    var decryptedNoteIds by remember { mutableStateOf<Set<Long>>(emptySet()) }
    
    // Silme onayı için state
    var noteToDelete by remember { mutableStateOf<Long?>(null) }
    
    // Success/Error mesajları için
    var snackbarMessage by remember { mutableStateOf<String?>(null) }
    var isLoading by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) { vm.load() }

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(16.dp)
    ) {
        // Header with gradient background
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .shadow(4.dp, RoundedCornerShape(12.dp)),
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.primaryContainer
            )
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        "🔐 Vought Secure Notes",
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                    Text(
                        "${notesWithEncryption.size} ${if (notesWithEncryption.size == 1) "note" else "notes"}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.7f)
                    )
                }
                IconButton(
                    onClick = onLockNow,
                    modifier = Modifier
                        .background(
                            MaterialTheme.colorScheme.primary,
                            RoundedCornerShape(8.dp)
                        )
                        .padding(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Lock,
                        contentDescription = "Lock app",
                        tint = MaterialTheme.colorScheme.onPrimary
                    )
                }
            }
        }

        Spacer(Modifier.height(16.dp))

        OutlinedTextField(
            value = text,
            onValueChange = { text = it },
            label = { Text("New note") },
            modifier = Modifier.fillMaxWidth(),
            singleLine = false,
            maxLines = 5
        )

        Spacer(Modifier.height(12.dp))

        Button(
            onClick = {
                if (text.isNotBlank()) {
                    isLoading = true
                    vm.add(text)
                    text = ""
                    snackbarMessage = "Note encrypted and saved securely!"
                    isLoading = false
                }
            },
            modifier = Modifier
                .fillMaxWidth()
                .height(56.dp),
            enabled = text.isNotBlank() && !isLoading
        ) {
            if (isLoading) {
                CircularProgressIndicator(
                    modifier = Modifier.size(20.dp),
                    color = MaterialTheme.colorScheme.onPrimary
                )
            } else {
                Icon(
                    imageVector = Icons.Default.Add,
                    contentDescription = null,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(Modifier.width(8.dp))
                Text("Add Secure Note", fontWeight = FontWeight.Bold)
            }
        }

        Spacer(Modifier.height(16.dp))

        // Silme onay dialogu
        noteToDelete?.let { noteId ->
            AlertDialog(
                onDismissRequest = { noteToDelete = null },
                title = { Text("Delete Note") },
                text = { Text("Are you sure you want to delete this note? This action cannot be undone.") },
                confirmButton = {
                    TextButton(
                        onClick = {
                            vm.delete(noteId)
                            // Silinen notu çözülmüş listeden de kaldır
                            decryptedNoteIds = decryptedNoteIds - noteId
                            noteToDelete = null
                        }
                    ) {
                        Text("Delete", color = MaterialTheme.colorScheme.error)
                    }
                },
                dismissButton = {
                    TextButton(
                        onClick = { noteToDelete = null }
                    ) {
                        Text("Cancel")
                    }
                }
            )
        }

        // Snackbar for feedback
        snackbarMessage?.let { message ->
            LaunchedEffect(message) {
                kotlinx.coroutines.delay(3000)
                snackbarMessage = null
            }
            Snackbar(
                modifier = Modifier.padding(16.dp),
                action = {
                    TextButton(onClick = { snackbarMessage = null }) {
                        Text("Dismiss")
                    }
                }
            ) {
                Text(message)
            }
        }

        if (notesWithEncryption.isEmpty()) {
            // Enhanced empty state
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.Create,
                        contentDescription = null,
                        modifier = Modifier.size(64.dp),
                        tint = MaterialTheme.colorScheme.secondary.copy(alpha = 0.6f)
                    )
                    Spacer(Modifier.height(16.dp))
                    Text(
                        "No secure notes yet",
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "Add your first encrypted note above",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f)
                    )
                }
            }
        } else {
            LazyColumn(
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(
                    items = notesWithEncryption,
                    key = { it.id }
                ) { noteData ->
                    val isDecrypted = decryptedNoteIds.contains(noteData.id)
                    
                    // Format date
                    val dateFormat = SimpleDateFormat("MMM dd, yyyy • HH:mm", Locale.getDefault())
                    val formattedDate = dateFormat.format(Date(noteData.createdAt))
                    
                    // Animation for card
                    val cardElevation by animateFloatAsState(
                        targetValue = if (isDecrypted) 8f else 4f,
                        animationSpec = tween(300),
                        label = "cardElevation"
                    )
                    
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .shadow(cardElevation.dp, RoundedCornerShape(12.dp))
                            .animateContentSize(),
                        colors = CardDefaults.cardColors(
                            containerColor = if (isDecrypted) {
                                MaterialTheme.colorScheme.surfaceVariant
                            } else {
                                MaterialTheme.colorScheme.surface
                            }
                        )
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    if (!isDecrypted) {
                                        // Biyometrik doğrulama yap
                                        BiometricHelper.authenticate(
                                            activity = activity,
                                            onSuccess = {
                                                // Başarılı olunca notu çözülmüş olarak işaretle
                                                decryptedNoteIds = decryptedNoteIds + noteData.id
                                            },
                                            onFail = { err ->
                                                // Hata durumunda bir şey yapma
                                            }
                                        )
                                    }
                                }
                                .padding(16.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = androidx.compose.ui.Alignment.CenterVertically
                        ) {
                            Column(
                                modifier = Modifier.weight(1f)
                            ) {
                                // Date and status row
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Icon(
                                            imageVector = if (isDecrypted) Icons.Default.Lock else Icons.Default.Lock,
                                            contentDescription = null,
                                            modifier = Modifier.size(16.dp),
                                            tint = if (isDecrypted) 
                                                MaterialTheme.colorScheme.primary 
                                            else 
                                                MaterialTheme.colorScheme.secondary
                                        )
                                        Spacer(Modifier.width(4.dp))
                                        Text(
                                            formattedDate,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f)
                                        )
                                    }
                                }
                                
                                Spacer(Modifier.height(8.dp))
                                
                                AnimatedContent(
                                    targetState = isDecrypted,
                                    transitionSpec = {
                                        fadeIn() + slideInVertically() togetherWith fadeOut() + slideOutVertically()
                                    },
                                    label = "noteContent"
                                ) { decrypted ->
                                    if (decrypted) {
                                        // Çözülmüş halini göster
                                        Text(
                                            noteData.decryptedText,
                                            style = MaterialTheme.typography.bodyLarge,
                                            fontWeight = FontWeight.Normal
                                        )
                                    } else {
                                        // Şifrelenmiş halini göster
                                        Column {
                                            Text(
                                                "Tap to decrypt with biometric",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.secondary,
                                                modifier = Modifier.padding(bottom = 4.dp)
                                            )
                                            Text(
                                                noteData.encryptedData.take(60) + if (noteData.encryptedData.length > 60) "..." else "",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f),
                                                fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace
                                            )
                                        }
                                    }
                                }
                            }
                            
                            // Butonlar
                            Row {
                                // Kilit butonu (sadece çözülmüş notlarda görünür)
                                if (isDecrypted) {
                                    IconButton(
                                        onClick = {
                                            // Notu tekrar şifreli haline döndür
                                            decryptedNoteIds = decryptedNoteIds - noteData.id
                                        }
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Lock,
                                            contentDescription = "Lock note",
                                            tint = MaterialTheme.colorScheme.secondary
                                        )
                                    }
                                }
                                
                                // Silme butonu
                                IconButton(
                                    onClick = {
                                        // Silme onayı için dialog göster
                                        noteToDelete = noteData.id
                                    },
                                    modifier = Modifier
                                        .background(
                                            MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.3f),
                                            RoundedCornerShape(8.dp)
                                        )
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Delete,
                                        contentDescription = "Delete note",
                                        tint = MaterialTheme.colorScheme.error,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
