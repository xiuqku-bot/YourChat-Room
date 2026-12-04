package com.yourchatroom.app

import android.Manifest
import android.content.pm.PackageManager
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import io.livekit.android.LiveKit
import io.livekit.android.room.Room
import io.livekit.android.room.participant.AudioTrackPublishOptions
import io.livekit.android.room.track.LocalAudioTrack
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

private val Ink = Color(0xFF101426)
private val Panel = Color(0xFF1A2036)
private val Violet = Color(0xFF8B7CFF)
private val Mint = Color(0xFF64E6C2)
private val Muted = Color(0xFF9AA3BD)

data class ChatRoom(val id: String, val name: String, val description: String, val isPrivate: Boolean, val members: Long)

class MainActivity : ComponentActivity() {
    private val micPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) {}
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            micPermission.launch(Manifest.permission.RECORD_AUDIO)
        }
        LiveKit.create(applicationContext)
        setContent { YourChatApp() }
    }
}

@Composable
fun YourChatApp() {
    val auth = remember { FirebaseAuth.getInstance() }
    var user by remember { mutableStateOf(auth.currentUser) }
    var activeRoom by remember { mutableStateOf<ChatRoom?>(null) }
    MaterialTheme(colorScheme = darkColorScheme(
        primary = Violet, secondary = Mint, background = Ink, surface = Panel,
        onBackground = Color.White, onSurface = Color.White
    )) {
        Surface(Modifier.fillMaxSize(), color = Ink) {
            if (user == null) {
                AuthScreen(onSignedIn = { user = auth.currentUser })
            } else if (activeRoom == null) {
                RoomLobby(user!!.email ?: "Member", onSignOut = {
                    auth.signOut(); user = null
                }, onJoin = { activeRoom = it })
            } else {
                VoiceRoomScreen(activeRoom!!, user!!.uid, onLeave = { activeRoom = null })
            }
        }
    }
}

@Composable
fun AuthScreen(onSignedIn: () -> Unit) {
    val auth = FirebaseAuth.getInstance()
    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var create by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    Column(Modifier.fillMaxSize().padding(26.dp), verticalArrangement = Arrangement.Center) {
        Brand()
        Spacer(Modifier.height(28.dp))
        Text(if (create) "Buat akun baru" else "Selamat datang kembali", fontSize = 25.sp, fontWeight = FontWeight.Bold)
        Text("Masuk untuk bergabung dalam percakapan.", color = Muted)
        Spacer(Modifier.height(22.dp))
        OutlinedTextField(email, { email = it }, label = { Text("Email") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
        Spacer(Modifier.height(10.dp))
        OutlinedTextField(password, { password = it }, label = { Text("Password") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
        if (error.isNotBlank()) Text(error, color = Color(0xFFFF8C9A))
        Spacer(Modifier.height(18.dp))
        Button(onClick = {
            scope.launch {
                busy = true; error = ""
                try {
                    if (create) auth.createUserWithEmailAndPassword(email.trim(), password).await()
                    else auth.signInWithEmailAndPassword(email.trim(), password).await()
                    onSignedIn()
                } catch (e: Exception) { error = e.localizedMessage ?: "Tidak dapat masuk." }
                busy = false
            }
        }, enabled = !busy && email.contains("@") && password.length >= 6,
            modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp)) {
            Text(if (busy) "Memproses..." else if (create) "Daftar" else "Masuk")
        }
        TextButton(onClick = { create = !create; error = "" }, modifier = Modifier.align(Alignment.CenterHorizontally)) {
            Text(if (create) "Sudah punya akun? Masuk" else "Belum punya akun? Daftar")
        }
        Text("Akun menggunakan Firebase Authentication.", color = Muted, fontSize = 12.sp)
    }
}

@Composable
fun Brand() {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(48.dp).background(Violet, RoundedCornerShape(16.dp)), contentAlignment = Alignment.Center) {
            Icon(Icons.Default.GraphicEq, null, tint = Color.White, modifier = Modifier.size(28.dp))
        }
        Spacer(Modifier.width(12.dp))
        Column {
            Text("YourChat", fontSize = 23.sp, fontWeight = FontWeight.ExtraBold)
            Text("ROOM", color = Mint, fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 3.sp)
        }
    }
}

@Composable
fun RoomLobby(email: String, onSignOut: () -> Unit, onJoin: (ChatRoom) -> Unit) {
    val db = FirebaseFirestore.getInstance()
    var rooms by remember { mutableStateOf<List<ChatRoom>>(emptyList()) }
    var showCreate by remember { mutableStateOf(false) }
    var name by remember { mutableStateOf("") }
    var description by remember { mutableStateOf("") }
    var private by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf("") }
    val scope = rememberCoroutineScope()

    DisposableEffect(Unit) {
        val listener = db.collection("rooms").addSnapshotListener { snap, _ ->
            rooms = snap?.documents?.mapNotNull { d ->
                ChatRoom(d.id, d.getString("name") ?: return@mapNotNull null,
                    d.getString("description") ?: "", d.getBoolean("private") ?: false,
                    d.getLong("members") ?: 0)
            }?.filter { !it.isPrivate } ?: emptyList()
        }
        onDispose { listener.remove() }
    }
    Column(Modifier.fillMaxSize().padding(horizontal = 20.dp)) {
        Spacer(Modifier.height(24.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Brand(); Spacer(Modifier.weight(1f))
            IconButton(onClick = onSignOut) { Icon(Icons.Default.Logout, "Keluar", tint = Muted) }
        }
        Spacer(Modifier.height(26.dp))
        Text("Halo, ${email.substringBefore("@")}", color = Muted)
        Text("Temukan ruang obrolanmu.", fontSize = 25.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(20.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Button(onClick = { showCreate = true }, modifier = Modifier.weight(1f)) {
                Icon(Icons.Default.Add, null); Spacer(Modifier.width(6.dp)); Text("Buat room")
            }
            OutlinedButton(onClick = { status = "Untuk room privat, gunakan undangan atau ID room." }, modifier = Modifier.weight(1f)) {
                Icon(Icons.Default.Lock, null); Spacer(Modifier.width(6.dp)); Text("Room privat")
            }
        }
        if (status.isNotBlank()) Text(status, color = Mint, fontSize = 12.sp)
        Spacer(Modifier.height(22.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("ROOM PUBLIK", color = Mint, fontWeight = FontWeight.Bold, letterSpacing = 1.5.sp, fontSize = 12.sp)
            Spacer(Modifier.weight(1f)); Text("${rooms.size} tersedia", color = Muted, fontSize = 12.sp)
        }
        Spacer(Modifier.height(12.dp))
        if (rooms.isEmpty()) {
            Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(Icons.Default.SpatialAudioOff, null, tint = Muted, modifier = Modifier.size(42.dp))
                    Text("Belum ada room publik", color = Muted)
                    Text("Buat room pertama dan mulai ngobrol.", color = Muted, fontSize = 12.sp)
                }
            }
        } else {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                items(rooms) { room ->
                    Card(colors = CardDefaults.cardColors(containerColor = Panel), shape = RoundedCornerShape(18.dp),
                        modifier = Modifier.fillMaxWidth().clickable { onJoin(room) }) {
                        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.size(46.dp).background(Violet.copy(alpha = .2f), CircleShape), contentAlignment = Alignment.Center) {
                                Icon(Icons.Default.Groups, null, tint = Violet)
                            }
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text(room.name, fontWeight = FontWeight.Bold)
                                Text(room.description.ifBlank { "Ruang obrolan komunitas" }, color = Muted, fontSize = 12.sp)
                            }
                            Column(horizontalAlignment = Alignment.End) {
                                Text("${room.members}", color = Mint, fontWeight = FontWeight.Bold)
                                Text("anggota", color = Muted, fontSize = 10.sp)
                            }
                        }
                    }
                }
            }
        }
    }
    if (showCreate) {
        AlertDialog(onDismissRequest = { showCreate = false },
            title = { Text("Buat room") },
            text = {
                Column {
                    OutlinedTextField(name, { name = it }, label = { Text("Nama room") }, singleLine = true)
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(description, { description = it }, label = { Text("Deskripsi") })
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(private, { private = it }); Text("Room privat")
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    if (name.isNotBlank()) scope.launch {
                        try {
                            val doc = db.collection("rooms").add(hashMapOf(
                                "name" to name.trim(), "description" to description.trim(),
                                "private" to private, "members" to 1L,
                                "createdAt" to System.currentTimeMillis(),
                                "createdBy" to FirebaseAuth.getInstance().currentUser?.uid
                            )).await()
                            val room = ChatRoom(doc.id, name.trim(), description.trim(), private, 1)
                            showCreate = false; name = ""; description = ""
                            onJoin(room)
                        } catch (e: Exception) { status = e.localizedMessage ?: "Gagal membuat room" }
                    }
                }) { Text("Buat") }
            },
            dismissButton = { TextButton(onClick = { showCreate = false }) { Text("Batal") } }
        )
    }
}

@Composable
fun VoiceRoomScreen(room: ChatRoom, uid: String, onLeave: () -> Unit) {
    var connected by remember { mutableStateOf(false) }
    var muted by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf("Menghubungkan audio...") }
    var lkRoom by remember { mutableStateOf<Room?>(null) }
    val scope = rememberCoroutineScope()

    LaunchedEffect(room.id) {
        try {
            // Set TOKEN_SERVER_URL in local.properties/build config before using a deployed token service.
            val tokenUrl = "https://YOUR_TOKEN_SERVER_URL/token?room=${room.id}&identity=$uid"
            val result = fetchToken(tokenUrl)
            val liveRoom = LiveKit.create(applicationContext)
            lkRoom = liveRoom
            liveRoom.connect(result.first, result.second)
            liveRoom.localParticipant.setMicrophoneEnabled(true)
            connected = true; message = "Kamu sudah terhubung"
        } catch (e: Exception) {
            message = "Audio belum terhubung. Konfigurasikan server token LiveKit."
        }
    }
    DisposableEffect(Unit) {
        onDispose { scope.launch { try { lkRoom?.disconnect() } catch (_: Exception) {} } }
    }
    Column(Modifier.fillMaxSize().padding(22.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onLeave) { Icon(Icons.Default.ArrowBack, "Kembali") }
            Column {
                Text("YOURCHAT ROOM", color = Mint, fontSize = 10.sp, letterSpacing = 2.sp)
                Text(room.name, fontWeight = FontWeight.Bold, fontSize = 21.sp)
            }
            Spacer(Modifier.weight(1f))
            Icon(Icons.Default.Circle, null, tint = if (connected) Mint else Color(0xFFFFB45E), modifier = Modifier.size(10.dp))
        }
        Spacer(Modifier.height(34.dp))
        Box(Modifier.size(124.dp).background(Violet.copy(alpha = .18f), CircleShape), contentAlignment = Alignment.Center) {
            Icon(Icons.Default.Groups, null, tint = Violet, modifier = Modifier.size(58.dp))
        }
        Spacer(Modifier.height(16.dp))
        Text(room.name, fontSize = 24.sp, fontWeight = FontWeight.Bold)
        Text(if (connected) "VOICE ROOM AKTIF" else "MENYIAPKAN VOICE ROOM", color = Mint, fontSize = 11.sp, letterSpacing = 1.5.sp)
        Spacer(Modifier.height(10.dp))
        Text(message, color = Muted, fontSize = 12.sp)
        Spacer(Modifier.weight(1f))
        Row(horizontalArrangement = Arrangement.spacedBy(24.dp), verticalAlignment = Alignment.CenterVertically) {
            FilledTonalIconButton(onClick = {
                scope.launch {
                    try {
                        muted = !muted
                        lkRoom?.localParticipant?.setMicrophoneEnabled(!muted)
                    } catch (_: Exception) {}
                }
            }, modifier = Modifier.size(64.dp)) {
                Icon(if (muted) Icons.Default.MicOff else Icons.Default.Mic, "Mikrofon", modifier = Modifier.size(28.dp))
            }
            FilledIconButton(onClick = onLeave, colors = IconButtonDefaults.filledIconButtonColors(containerColor = Color(0xFFE45C70)),
                modifier = Modifier.size(72.dp)) {
                Icon(Icons.Default.CallEnd, "Keluar", modifier = Modifier.size(30.dp))
            }
        }
        Spacer(Modifier.height(28.dp))
    }
}

private fun fetchToken(endpoint: String): Pair<String, String> {
    val connection = URL(endpoint).openConnection() as HttpURLConnection
    connection.connectTimeout = 10000
    connection.readTimeout = 10000
    return try {
        val json = JSONObject(connection.inputStream.bufferedReader().use { it.readText() })
        json.getString("url") to json.getString("token")
    } finally { connection.disconnect() }
}
