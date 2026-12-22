package com.lawrencedepp.savenoty

import android.content.ComponentName
import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.TextButton
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.DeleteForever
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.lifecycleScope
import com.lawrencedepp.savenoty.data.NotificationStore
import com.lawrencedepp.savenoty.data.SavedNotification
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val Charcoal = Color(0xFF171B20)
private val Panel = Color(0xFF242B32)
private val Turquoise = Color(0xFF35C6B0)
private val PrimaryText = Color(0xFFF1F4F5)
private val MutedText = Color(0xFFAAB4BC)

class MainActivity : ComponentActivity() {
    private var notifications by mutableStateOf<List<SavedNotification>>(emptyList())
    private var query by mutableStateOf("")
    private var permissionEnabled by mutableStateOf(false)
    private var listenerConnected by mutableStateOf(false)
    private var captureError by mutableStateOf<String?>(null)
    private var selectedTab by mutableStateOf("all")
    private var selectedIds by mutableStateOf<Set<Long>>(emptySet())

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme {
                SaveNotyHome(
                    notifications = notifications,
                    selectedTab = selectedTab,
                    selectedIds = selectedIds,
                    onSelectionChange = { id, checked -> selectedIds = if (checked) selectedIds + id else selectedIds - id },
                    onDeleteSelected = { deleteSelected() },
                    onExportSelected = { exportSelected() },
                    onTabChange = { selectedTab = it; selectedIds = emptySet(); loadArchive() },
                    query = query,
                    onQueryChange = { query = it },
                    permissionEnabled = permissionEnabled,
                    listenerConnected = listenerConnected,
                    captureError = captureError,
                    onEnableNotifications = {
                        startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
                    },
                    onFavorite = { id, favorite -> updateFavorite(id, favorite) },
                    onDelete = { id -> moveToTrash(id) },
                    onRestore = { id -> restoreFromTrash(id) },
                    onDeletePermanently = { id -> deletePermanently(id) }
                )
            }
        }
    }

    override fun onResume() {
        super.onResume()
        permissionEnabled = isNotificationAccessEnabled()
        val status = getSharedPreferences("savenoty_status", MODE_PRIVATE)
        listenerConnected = status.getBoolean("listener_connected", false)
        captureError = status.getString("last_capture_error", null)
        loadArchive()
    }

    private fun loadArchive() {
        lifecycleScope.launch {
            notifications = withContext(Dispatchers.IO) {
                NotificationStore(applicationContext).use { store ->
                    when (selectedTab) {
                        "favorites" -> store.favorites()
                        "trash" -> store.trash()
                        else -> store.recent()
                    }
                }
            }
        }
    }

    private fun updateFavorite(id: Long, favorite: Boolean) {
        lifecycleScope.launch {
            withContext(Dispatchers.IO) {
                NotificationStore(applicationContext).use { it.setFavorite(id, favorite) }
            }
            loadArchive()
        }
    }

    private fun moveToTrash(id: Long) {
        lifecycleScope.launch {
            withContext(Dispatchers.IO) {
                NotificationStore(applicationContext).use { it.moveToTrash(listOf(id)) }
            }
            loadArchive()
        }
    }

    private fun deleteSelected() {
        val ids = selectedIds.toList()
        if (ids.isEmpty()) return
        lifecycleScope.launch {
            withContext(Dispatchers.IO) {
                NotificationStore(applicationContext).use { store ->
                    if (selectedTab == "trash") store.deletePermanently(ids) else store.moveToTrash(ids)
                }
            }
            selectedIds = emptySet()
            loadArchive()
        }
    }

    private fun exportSelected() {
        val chosen = notifications.filter { it.id in selectedIds }
        if (chosen.isEmpty()) return
        val exportText = chosen.joinToString("\n\n--------------------\n\n") { item ->
            buildString {
                append(item.appName)
                append(" — ")
                append(formatDate(item.postedAt))
                if (item.title.isNotBlank()) {
                    append("\n")
                    append(item.title)
                }
                if (item.body.isNotBlank()) {
                    append("\n")
                    append(item.body)
                }
            }
        }
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, "SaveNoty - الإشعارات المحفوظة")
            putExtra(Intent.EXTRA_TEXT, exportText)
        }
        startActivity(Intent.createChooser(send, "تصدير الإشعارات"))
    }

    private fun restoreFromTrash(id: Long) {
        lifecycleScope.launch {
            withContext(Dispatchers.IO) {
                NotificationStore(applicationContext).use { it.restore(listOf(id)) }
            }
            loadArchive()
        }
    }

    private fun deletePermanently(id: Long) {
        lifecycleScope.launch {
            withContext(Dispatchers.IO) {
                NotificationStore(applicationContext).use { it.deletePermanently(listOf(id)) }
            }
            loadArchive()
        }
    }

    private fun isNotificationAccessEnabled(): Boolean {
        val expected = ComponentName(this, com.lawrencedepp.savenoty.notification.SaveNotyListenerService::class.java)
        val enabled = Settings.Secure.getString(
            contentResolver, "enabled_notification_listeners"
        ) ?: return false
        return enabled.split(':').any { ComponentName.unflattenFromString(it) == expected }
    }
}

@Composable
private fun SaveNotyHome(
    notifications: List<SavedNotification>,
    selectedTab: String,
    selectedIds: Set<Long>,
    onSelectionChange: (Long, Boolean) -> Unit,
    onDeleteSelected: () -> Unit,
    onExportSelected: () -> Unit,
    onTabChange: (String) -> Unit,
    query: String,
    onQueryChange: (String) -> Unit,
    permissionEnabled: Boolean,
    listenerConnected: Boolean,
    captureError: String?,
    onEnableNotifications: () -> Unit,
    onFavorite: (Long, Boolean) -> Unit,
    onDelete: (Long) -> Unit,
    onRestore: (Long) -> Unit,
    onDeletePermanently: (Long) -> Unit
) {
    val filtered = notifications.filter {
        query.isBlank() ||
            it.title.contains(query, ignoreCase = true) ||
            it.body.contains(query, ignoreCase = true) ||
            it.appName.contains(query, ignoreCase = true)
    }

    Surface(modifier = Modifier.fillMaxSize(), color = Charcoal) {
        Column(
            modifier = Modifier.fillMaxSize().padding(horizontal = 18.dp, vertical = 22.dp),
            horizontalAlignment = Alignment.End
        ) {
            Text("SaveNoty", color = Turquoise, fontSize = 29.sp, fontWeight = FontWeight.Bold)
            Text("laweence depp", color = MutedText, fontSize = 12.sp)
            Spacer(Modifier.height(5.dp))
            Text("أرشيف إشعاراتك المحلي", color = PrimaryText, fontSize = 18.sp)
            Spacer(Modifier.height(14.dp))

            Column(
                modifier = Modifier.fillMaxWidth().background(Panel, RoundedCornerShape(16.dp)).padding(14.dp),
                horizontalAlignment = Alignment.End
            ) {
                Text(
                    when {
                        !permissionEnabled -> "يلزم تفعيل الوصول إلى الإشعارات"
                        listenerConnected -> "خدمة التقاط الإشعارات متصلة"
                        else -> "الصلاحية مفعّلة — بانتظار اتصال خدمة الالتقاط"
                    },
                    color = if (permissionEnabled && listenerConnected) Turquoise else PrimaryText,
                    fontWeight = FontWeight.SemiBold
                )
                if (!captureError.isNullOrBlank()) {
                    Spacer(Modifier.height(5.dp))
                    Text("تنبيه: $captureError", color = Color(0xFFFFB36B), fontSize = 12.sp)
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    "تُحفظ الإشعارات الجديدة محلياً على هذا الجهاز.",
                    color = MutedText,
                    fontSize = 13.sp
                )
                Spacer(Modifier.height(10.dp))
                Button(
                    onClick = onEnableNotifications,
                    colors = ButtonDefaults.buttonColors(containerColor = Turquoise),
                    shape = RoundedCornerShape(10.dp)
                ) {
                    Text(if (permissionEnabled) "إدارة صلاحية الإشعارات" else "تفعيل حفظ الإشعارات", color = Charcoal)
                }
            }

            Spacer(Modifier.height(14.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                TextButton(onClick = { onTabChange("all") }) {
                    Text("الكل", color = if (selectedTab == "all") Turquoise else MutedText)
                }
                TextButton(onClick = { onTabChange("favorites") }) {
                    Text("المفضلة", color = if (selectedTab == "favorites") Turquoise else MutedText)
                }
                TextButton(onClick = { onTabChange("trash") }) {
                    Text("المحذوفات", color = if (selectedTab == "trash") Turquoise else MutedText)
                }
            }
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                TextButton(onClick = onDeleteSelected, enabled = selectedIds.isNotEmpty()) {
                    Text(if (selectedTab == "trash") "حذف المحدد نهائياً" else "حذف المحدد", color = if (selectedIds.isNotEmpty()) Turquoise else MutedText)
                }
                TextButton(onClick = onExportSelected, enabled = selectedIds.isNotEmpty() && selectedTab != "trash") {
                    Text("تصدير المحدد", color = if (selectedIds.isNotEmpty() && selectedTab != "trash") Turquoise else MutedText)
                }
                Text(selectedIds.size.toString() + " محدد", color = MutedText, fontSize = 12.sp)
            }
            OutlinedTextField(
                value = query,
                onValueChange = onQueryChange,
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                label = { Text("ابحث في الإشعارات") },
                shape = RoundedCornerShape(12.dp)
            )
            Spacer(Modifier.height(10.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("${filtered.size} إشعار", color = MutedText, fontSize = 13.sp)
                Text("الأحدث أولاً", color = MutedText, fontSize = 13.sp)
            }
            Spacer(Modifier.height(8.dp))
            if (filtered.isEmpty()) {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(top = 34.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        if (notifications.isEmpty()) "لم تُحفظ إشعارات بعد" else "لا توجد نتائج مطابقة",
                        color = PrimaryText,
                        fontSize = 16.sp
                    )
                    Text(
                        "ستظهر هنا الإشعارات التي تصل بعد تفعيل الخدمة.",
                        color = MutedText,
                        fontSize = 13.sp
                    )
                }
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(filtered, key = { it.id }) { item ->
                        NotificationCard(
                            item = item,
                            selected = item.id in selectedIds,
                            onSelectionChange = { onSelectionChange(item.id, it) },
                            onFavorite = { onFavorite(item.id, !item.isFavorite) },
                            onDelete = { onDelete(item.id) },
                            inTrash = selectedTab == "trash",
                            onRestore = { onRestore(item.id) },
                            onDeletePermanently = { onDeletePermanently(item.id) }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun NotificationCard(
    item: SavedNotification,
    selected: Boolean,
    onSelectionChange: (Boolean) -> Unit,
    onFavorite: () -> Unit,
    onDelete: () -> Unit,
    inTrash: Boolean,
    onRestore: () -> Unit,
    onDeletePermanently: () -> Unit
) {
    Column(
        modifier = Modifier.fillMaxWidth().background(Panel, RoundedCornerShape(14.dp)).padding(13.dp),
        horizontalAlignment = Alignment.End
    ) {
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Checkbox(checked = selected, onCheckedChange = onSelectionChange)
            if (inTrash) {
                IconButton(onClick = onDeletePermanently) {
                    Icon(Icons.Filled.DeleteForever, contentDescription = "حذف نهائي", tint = MutedText)
                }
                IconButton(onClick = onRestore) {
                    Icon(Icons.Filled.Restore, contentDescription = "استعادة", tint = Turquoise)
                }
            } else {
                IconButton(onClick = onDelete) {
                    Icon(Icons.Filled.DeleteOutline, contentDescription = "نقل إلى المحذوفات", tint = MutedText)
                }
                IconButton(onClick = onFavorite) {
                    Icon(
                        if (item.isFavorite) Icons.Filled.Star else Icons.Filled.StarBorder,
                        contentDescription = "تبديل المفضلة",
                        tint = if (item.isFavorite) Turquoise else MutedText
                    )
                }
            }
            Spacer(Modifier.weight(1f))
            Column(horizontalAlignment = Alignment.End) {
                Text(item.appName, color = Turquoise, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                Text(formatDate(item.postedAt), color = MutedText, fontSize = 11.sp)
            }
        }
        if (item.title.isNotBlank()) {
            Spacer(Modifier.height(5.dp))
            Text(item.title, color = PrimaryText, fontSize = 15.sp, fontWeight = FontWeight.Bold)
        }
        if (item.body.isNotBlank()) {
            Spacer(Modifier.height(4.dp))
            Text(item.body, color = MutedText, fontSize = 13.sp)
        }
    }
}

private fun formatDate(time: Long): String =
    SimpleDateFormat("yyyy/MM/dd  HH:mm", Locale.getDefault()).format(Date(time))
