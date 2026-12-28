package com.nyxie.companion.ui.screens

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Base64
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nyxie.companion.model.NyxieThemeSpec
import com.nyxie.companion.model.TodoItem
import com.nyxie.companion.model.UserProfile
import com.nyxie.companion.network.NyxieClient
import com.nyxie.companion.ui.components.CinemaCard
import java.io.ByteArrayOutputStream
import java.util.Calendar

fun timeGreeting(name: String): String {
    val h = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
    val part = when {
        h in 5..11 -> "Good Morning"
        h in 12..16 -> "Good Afternoon"
        h in 17..20 -> "Good Evening"
        else -> "Good Night"
    }
    return "$part, ${name.ifBlank { "Owner" }}"
}

@Composable
fun ProfileAvatarImage(
    avatarB64: String,
    name: String,
    theme: NyxieThemeSpec,
    sizeDp: Int = 32,
) {
    val bmp = remember(avatarB64) {
        if (avatarB64.isBlank()) null
        else try {
            val bytes = Base64.decode(avatarB64, Base64.DEFAULT)
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
        } catch (_: Exception) {
            null
        }
    }
    if (bmp != null) {
        Image(
            bitmap = bmp,
            contentDescription = "Profile Avatar",
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .size(sizeDp.dp)
                .clip(CircleShape),
        )
    } else {
        Box(
            modifier = Modifier
                .size(sizeDp.dp)
                .clip(CircleShape)
                .background(theme.secondary.copy(alpha = 0.35f)),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = (name.firstOrNull() ?: 'O').uppercase(),
                color = theme.primary,
                fontWeight = FontWeight.Bold,
                fontSize = (sizeDp / 2.2f).sp,
            )
        }
    }
}

@Composable
fun ProfileScreen(
    client: NyxieClient,
    theme: NyxieThemeSpec,
    profile: UserProfile,
    todos: List<TodoItem>,
) {
    val ctx = LocalContext.current
    var draft by remember(profile) { mutableStateOf(profile) }
    var newTodo by remember { mutableStateOf("") }

    val imagePicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        try {
            ctx.contentResolver.openInputStream(uri)?.use { stream ->
                val raw = BitmapFactory.decodeStream(stream)
                if (raw != null) {
                    val scaled = Bitmap.createScaledBitmap(raw, 256, 256, true)
                    val out = ByteArrayOutputStream()
                    scaled.compress(Bitmap.CompressFormat.JPEG, 82, out)
                    val b64 = Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
                    draft = draft.copy(avatarB64 = b64)
                }
            }
        } catch (_: Exception) {
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        CinemaCard(theme = theme) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Box(
                    modifier = Modifier.clickable { imagePicker.launch("image/*") },
                    contentAlignment = Alignment.BottomEnd,
                ) {
                    ProfileAvatarImage(draft.avatarB64, draft.name, theme, sizeDp = 76)
                    Surface(
                        shape = CircleShape,
                        color = theme.secondary,
                        modifier = Modifier.size(24.dp),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(Icons.Default.CameraAlt, contentDescription = "Pick Photo", tint = Color.White, modifier = Modifier.size(14.dp))
                        }
                    }
                }
                Column(Modifier.weight(1f)) {
                    Text(timeGreeting(draft.name), color = theme.primary, fontSize = 18.sp, fontWeight = FontWeight.Light)
                    Text("Tap photo to update profile picture", color = theme.textMuted, fontSize = 11.sp)
                }
            }
        }

        CinemaCard(theme = theme) {
            Text("PERSONAL DETAILS & BIO", color = theme.secondary, fontSize = 11.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(value = draft.name, onValueChange = { draft = draft.copy(name = it) }, label = { Text("Name") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
            Spacer(Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(value = draft.age, onValueChange = { draft = draft.copy(age = it) }, label = { Text("Age") }, modifier = Modifier.weight(1f), singleLine = true)
                OutlinedTextField(value = draft.height, onValueChange = { draft = draft.copy(height = it) }, label = { Text("Height") }, modifier = Modifier.weight(1f), singleLine = true)
                OutlinedTextField(value = draft.weight, onValueChange = { draft = draft.copy(weight = it) }, label = { Text("Weight") }, modifier = Modifier.weight(1f), singleLine = true)
            }
            Spacer(Modifier.height(6.dp))
            OutlinedTextField(value = draft.bio, onValueChange = { draft = draft.copy(bio = it) }, label = { Text("About / Bio") }, modifier = Modifier.fillMaxWidth(), maxLines = 3)
        }

        CinemaCard(theme = theme) {
            Text("SOCIAL HANDLES", color = theme.secondary, fontSize = 11.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(value = draft.instagram, onValueChange = { draft = draft.copy(instagram = it) }, label = { Text("Instagram") }, modifier = Modifier.weight(1f), singleLine = true)
                OutlinedTextField(value = draft.twitter, onValueChange = { draft = draft.copy(twitter = it) }, label = { Text("Twitter / X") }, modifier = Modifier.weight(1f), singleLine = true)
            }
            Spacer(Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(value = draft.facebook, onValueChange = { draft = draft.copy(facebook = it) }, label = { Text("Facebook") }, modifier = Modifier.weight(1f), singleLine = true)
                OutlinedTextField(value = draft.youtube, onValueChange = { draft = draft.copy(youtube = it) }, label = { Text("YouTube") }, modifier = Modifier.weight(1f), singleLine = true)
            }
            Spacer(Modifier.height(10.dp))
            Button(
                onClick = { client.saveProfile(draft) },
                modifier = Modifier.fillMaxWidth(),
                colors = ButtonDefaults.buttonColors(containerColor = theme.primary, contentColor = theme.background),
            ) {
                Text("Save & Sync Profile", fontWeight = FontWeight.Bold)
            }
        }

        CinemaCard(theme = theme) {
            Text("MY TO-DO LIST", color = theme.secondary, fontSize = 11.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    value = newTodo,
                    onValueChange = { newTodo = it },
                    placeholder = { Text("Add personal task...", fontSize = 12.sp) },
                    modifier = Modifier.weight(1f),
                    singleLine = true,
                )
                Button(onClick = {
                    if (newTodo.isNotBlank()) {
                        client.addTodo(newTodo)
                        newTodo = ""
                    }
                }) { Text("Add") }
            }
            Spacer(Modifier.height(8.dp))
            todos.forEach { t ->
                Surface(
                    onClick = { client.toggleTodo(t.id) },
                    shape = RoundedCornerShape(10.dp),
                    color = theme.surfaceElevated,
                    border = BorderStroke(1.dp, if (t.done) Color(0xFF22C55E).copy(alpha = 0.45f) else theme.amber.copy(alpha = 0.45f)),
                    modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp),
                ) {
                    Row(Modifier.padding(horizontal = 12.dp, vertical = 10.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(t.title, color = theme.text, fontSize = 13.sp)
                        Text(if (t.done) "done" else t.badge, color = if (t.done) Color(0xFF22C55E) else theme.amber, fontSize = 11.sp)
                    }
                }
            }
        }
    }
}
