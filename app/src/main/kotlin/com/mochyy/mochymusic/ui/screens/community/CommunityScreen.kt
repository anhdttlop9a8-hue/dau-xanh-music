package com.mochyy.mochymusic.ui.screens.community

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.ui.graphics.luminance
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.navigation.NavController
import coil3.compose.AsyncImage
import com.mochyy.mochymusic.LocalPlayerAwareWindowInsets
import com.mochyy.mochymusic.LocalPlayerConnection
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.community.AdminAnnouncement
import com.mochyy.mochymusic.community.CloudConfig
import com.mochyy.mochymusic.community.CommunityManager
import com.mochyy.mochymusic.community.CommunityUserProfile
import com.mochyy.mochymusic.community.SongPlayStat
import com.mochyy.mochymusic.playback.queues.YouTubeQueue
import com.mochyy.mochymusic.ui.theme.DauXanhPalette
import com.mochyy.mochymusic.ui.theme.InterFontFamily
import com.mochyy.mochymusic.ui.theme.RoundedCornerShape
import com.mochyy.mochymusic.ui.theme.rememberDauXanhPalette
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.launch

@EntryPoint
@InstallIn(SingletonComponent::class)
interface CommunityEntryPoint {
    fun communityManager(): CommunityManager
}

@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun CommunityScreen(navController: NavController) {
    val context = LocalContext.current
    val playerConnection = LocalPlayerConnection.current
    val scope = rememberCoroutineScope()
    val palette = rememberDauXanhPalette()
    val manager = remember(context) {
        EntryPointAccessors.fromApplication(context.applicationContext, CommunityEntryPoint::class.java).communityManager()
    }

    val session by manager.session.collectAsState()
    val users by manager.users.collectAsState()
    val topSongs by manager.topSongs.collectAsState()
    val announcements by manager.announcements.collectAsState()
    val reports by manager.reports.collectAsState()
    val remoteConfig by manager.remoteConfig.collectAsState()
    val googleEnabled by manager.googleEnabled.collectAsState()
    val isLoading by manager.isLoading.collectAsState()
    val onlineCount = remember(users) { manager.onlineUsersCount() }

    var configured by remember { mutableStateOf(CloudConfig.isConfigured(context)) }
    var showCloudConfigDialog by remember { mutableStateOf(false) }
    var showAuthDialog by remember { mutableStateOf(false) }
    var showProfileEditDialog by remember { mutableStateOf(false) }
    val (localUsername) = com.mochyy.mochymusic.utils.rememberPreference(com.mochyy.mochymusic.constants.UsernameKey, defaultValue = "")
    val (localProfilePic) = com.mochyy.mochymusic.utils.rememberPreference(com.mochyy.mochymusic.constants.ProfilePicUriKey, defaultValue = "")
    val (localAvatarFrame) = com.mochyy.mochymusic.utils.rememberPreference(com.mochyy.mochymusic.constants.AvatarFrameKey, defaultValue = "none")
    var activeTab by remember { mutableIntStateOf(0) } // 0 = Users, 1 = Top Songs, 2 = Announcements / Admin
    var adminSubTab by remember { mutableIntStateOf(0) } // 0 = Broadcast, 1 = Manage Users, 2 = System & Reports

    var announceTitle by remember { mutableStateOf("") }
    var announceBody by remember { mutableStateOf("") }
    var editingAnnouncement by remember { mutableStateOf<AdminAnnouncement?>(null) }
    var adminStatus by remember { mutableStateOf<String?>(null) }
    var userSearch by remember { mutableStateOf("") }
    var userFilter by remember { mutableIntStateOf(0) } // 0=All, 1=Admin, 2=Banned
    var pendingConfirm by remember { mutableStateOf<Triple<String, String, () -> Unit>?>(null) }

    var cfgMinVersion by remember(remoteConfig) { mutableStateOf(remoteConfig?.minVersion ?: "1.0.0") }
    var cfgForceUrl by remember(remoteConfig) {
        mutableStateOf(remoteConfig?.forceUpdateUrl ?: "https://github.com/anhdttlop9a8-hue/dau-xanh-music/releases/latest")
    }
    var cfgMaintMode by remember(remoteConfig) { mutableStateOf(remoteConfig?.maintenanceMode ?: false) }
    var cfgMaintMsg by remember(remoteConfig) { mutableStateOf(remoteConfig?.maintenanceMessage ?: "") }

    LaunchedEffect(configured) {
        if (configured) manager.refreshFeed()
    }

    val topBarPad = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val bottomPad = LocalPlayerAwareWindowInsets.current.asPaddingValues().calculateBottomPadding()

    val fieldColors = OutlinedTextFieldDefaults.colors(
        focusedTextColor = palette.titleText,
        unfocusedTextColor = palette.titleText,
        focusedBorderColor = palette.accent,
        unfocusedBorderColor = palette.hairline,
        focusedLabelColor = palette.accent,
        unfocusedLabelColor = palette.mutedText,
    )

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(palette.pageBg),
    ) {
        // Header
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = topBarPad + 12.dp, start = 16.dp, end = 16.dp, bottom = 12.dp),
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(palette.cardBg)
                    .border(1.dp, palette.hairline, CircleShape)
                    .clickable { navController.navigateUp() },
            ) {
                Icon(
                    painter = painterResource(R.drawable.arrow_back),
                    contentDescription = "Quay lại",
                    tint = palette.titleText,
                    modifier = Modifier.size(20.dp),
                )
            }
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Cộng đồng Đậu xanh",
                    fontFamily = InterFontFamily,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold,
                    color = palette.titleText,
                )
                Text(
                    text = if (configured) "$onlineCount đang online (5p) · ${users.size} thành viên" else "Chưa nối máy chủ Cloud",
                    fontFamily = InterFontFamily,
                    fontSize = 12.sp,
                    color = palette.accent,
                )
            }
            Box(
                modifier = Modifier
                    .clip(CircleShape)
                    .background(if (session == null) palette.accent else palette.cardBg)
                    .border(1.dp, if (session == null) palette.accent else palette.hairline, CircleShape)
                    .clickable {
                        if (!configured) showCloudConfigDialog = true
                        else if (session == null) showAuthDialog = true
                        else scope.launch { manager.refreshFeed() }
                    }
                    .padding(horizontal = 14.dp, vertical = 9.dp),
            ) {
                Text(
                    text = if (session == null) "Đăng nhập" else if (isLoading) "Đang tải..." else "Làm mới",
                    fontFamily = InterFontFamily,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    color = if (session == null) palette.onAccent else palette.titleText,
                )
            }
        }

        // Main Tabs
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 6.dp),
        ) {
            CommunityTabChip("Mọi người (${users.size})", activeTab == 0, palette, Modifier.weight(1f)) { activeTab = 0 }
            CommunityTabChip("Top bài Hot", activeTab == 1, palette, Modifier.weight(1f)) { activeTab = 1 }
            CommunityTabChip(
                if (session?.isAdmin == true) "Quản trị Admin" else "Thông báo",
                activeTab == 2,
                palette,
                Modifier.weight(1f),
            ) { activeTab = 2 }
        }

        PullToRefreshBox(
            isRefreshing = isLoading,
            onRefresh = { if (configured) scope.launch { manager.refreshFeed() } },
            modifier = Modifier.fillMaxSize(),
        ) {
        LazyColumn(
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = bottomPad + 28.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.fillMaxSize(),
        ) {
            if (!configured) {
                item(key = "not_configured") {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(18.dp))
                            .background(palette.cardBg)
                            .border(1.dp, palette.accent.copy(alpha = 0.4f), RoundedCornerShape(18.dp))
                            .padding(16.dp),
                    ) {
                        Text(
                            text = "Cần kết nối Supabase Cloud",
                            fontFamily = InterFontFamily,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold,
                            color = palette.accent,
                        )
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = "Nhập Project URL và Publishable Key để đồng bộ cộng đồng và bảng điều khiển Admin.",
                            fontFamily = InterFontFamily,
                            fontSize = 13.sp,
                            color = palette.bodyText,
                        )
                        Spacer(Modifier.height(12.dp))
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(palette.accent)
                                .clickable { showCloudConfigDialog = true }
                                .padding(vertical = 11.dp),
                        ) {
                            Text(
                                text = "Cấu hình Supabase URL & Key",
                                fontFamily = InterFontFamily,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold,
                                color = palette.onAccent,
                            )
                        }
                    }
                }
            }

            session?.let { cur ->
                item(key = "account_banner") {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .background(palette.cardBg)
                            .border(1.dp, palette.accent.copy(alpha = if (cur.isAdmin) 0.55f else 0.18f), RoundedCornerShape(16.dp))
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                    ) {
                        val myPhoto: Any? = localProfilePic.ifBlank { cur.avatarUrl }.takeIf { it.isNotBlank() }?.let {
                            if (it.contains("://")) it else "file://$it"
                        }
                        val myFrame = localAvatarFrame.takeIf { it.isNotBlank() && it != "none" } ?: cur.avatarFrame
                        com.mochyy.mochymusic.ui.component.FramedAvatar(
                            photo = myPhoto,
                            frameId = myFrame,
                            size = 48.dp,
                            fallbackText = localUsername.ifBlank { cur.username },
                            modifier = Modifier.clickable { showProfileEditDialog = true },
                        )
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = if (cur.isAdmin) "Admin: ${localUsername.ifBlank { cur.username }}" else "Đang đăng nhập: ${localUsername.ifBlank { cur.username }}",
                                fontFamily = InterFontFamily,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (cur.isAdmin) palette.accent else palette.titleText,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = "Hoạt động nghe nhạc đang đồng bộ công khai với cộng đồng",
                                fontFamily = InterFontFamily,
                                fontSize = 11.sp,
                                color = palette.mutedText,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Text(
                            text = "Sửa hồ sơ",
                            fontFamily = InterFontFamily,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = palette.accent,
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(palette.accent.copy(alpha = 0.14f))
                                .clickable { showProfileEditDialog = true }
                                .padding(horizontal = 9.dp, vertical = 5.dp),
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = "Đăng xuất",
                            fontFamily = InterFontFamily,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = palette.danger,
                            modifier = Modifier
                                .clickable { manager.signOut() }
                                .padding(horizontal = 6.dp, vertical = 5.dp),
                        )
                    }
                }
            }

            when (activeTab) {
                0 -> {
                    if (isLoading && users.isEmpty()) {
                        item(key = "loading_users") {
                            Box(Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
                                CircularProgressIndicator(color = palette.accent)
                            }
                        }
                    }
                    items(users, key = { it.id }) { user ->
                        UserListeningCard(user = user, palette = palette) { songId ->
                            if (songId.isNotBlank()) {
                                playerConnection?.playQueue(YouTubeQueue.radio(songId))
                            }
                        }
                    }
                }

                1 -> {
                    items(topSongs, key = { it.songId }) { stat ->
                        TopSongStatCard(stat = stat, palette = palette) {
                            if (stat.songId.isNotBlank()) {
                                playerConnection?.playQueue(YouTubeQueue.radio(stat.songId))
                            }
                        }
                    }
                }

                2 -> {
                    if (session?.isAdmin == true) {
                        item(key = "admin_overview_and_subtabs") {
                            val totalHours = users.sumOf { it.totalListenMs } / 3_600_000L
                            val playingCount = users.count { it.isPlaying }
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(18.dp))
                                    .background(palette.cardBg)
                                    .border(1.dp, palette.accent.copy(alpha = 0.45f), RoundedCornerShape(18.dp))
                                    .padding(14.dp),
                            ) {
                                Text(
                                    text = "Trung tâm Quản trị Admin",
                                    fontFamily = InterFontFamily,
                                    fontSize = 16.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = palette.accent,
                                )
                                Spacer(Modifier.height(6.dp))
                                Text(
                                    text = "User: ${users.size} · Online 5p: $onlineCount · Đang nghe: $playingCount · Tổng giờ: ${totalHours}g · Báo lỗi: ${reports.size}",
                                    fontFamily = InterFontFamily,
                                    fontSize = 12.sp,
                                    color = palette.bodyText,
                                )
                                Spacer(Modifier.height(10.dp))
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                                    CommunityTabChip("Thông báo", adminSubTab == 0, palette, Modifier.weight(1f)) { adminSubTab = 0 }
                                    CommunityTabChip("Quản lý User", adminSubTab == 1, palette, Modifier.weight(1f)) { adminSubTab = 1 }
                                    CommunityTabChip("Hệ thống (${reports.size})", adminSubTab == 2, palette, Modifier.weight(1f)) { adminSubTab = 2 }
                                }
                                adminStatus?.let { msg ->
                                    Spacer(Modifier.height(8.dp))
                                    Text(msg, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = palette.accent)
                                }
                            }
                        }

                        if (adminSubTab == 0) {
                            item(key = "admin_broadcast_form") {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(18.dp))
                                        .background(palette.cardBg)
                                        .border(1.dp, palette.hairline, RoundedCornerShape(18.dp))
                                        .padding(14.dp),
                                ) {
                                    Text(
                                        text = if (editingAnnouncement != null) "Chỉnh sửa thông báo #${editingAnnouncement!!.id}" else "Tạo thông báo nổi mới",
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = palette.titleText,
                                    )
                                    Spacer(Modifier.height(8.dp))
                                    OutlinedTextField(
                                        value = announceTitle,
                                        onValueChange = { announceTitle = it },
                                        label = { Text("Tiêu đề thông báo") },
                                        singleLine = true,
                                        colors = fieldColors,
                                        modifier = Modifier.fillMaxWidth(),
                                    )
                                    Spacer(Modifier.height(8.dp))
                                    OutlinedTextField(
                                        value = announceBody,
                                        onValueChange = { announceBody = it },
                                        label = { Text("Nội dung gửi toàn ứng dụng") },
                                        minLines = 3,
                                        colors = fieldColors,
                                        modifier = Modifier.fillMaxWidth(),
                                    )
                                    Spacer(Modifier.height(10.dp))
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                                        if (editingAnnouncement != null) {
                                            Box(
                                                contentAlignment = Alignment.Center,
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .clip(RoundedCornerShape(12.dp))
                                                    .background(palette.hairline)
                                                    .clickable {
                                                        editingAnnouncement = null
                                                        announceTitle = ""
                                                        announceBody = ""
                                                    }
                                                    .padding(vertical = 12.dp),
                                            ) {
                                                Text("Hủy sửa", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = palette.titleText)
                                            }
                                        }
                                        Box(
                                            contentAlignment = Alignment.Center,
                                            modifier = Modifier
                                                .weight(2f)
                                                .clip(RoundedCornerShape(12.dp))
                                                .background(palette.accent)
                                                .clickable {
                                                    if (announceTitle.isBlank() || announceBody.isBlank()) {
                                                        adminStatus = "Nhập đủ tiêu đề và nội dung"
                                                        return@clickable
                                                    }
                                                    val editing = editingAnnouncement
                                                    adminStatus = if (editing != null) "Đang lưu sửa..." else "Đang gửi..."
                                                    scope.launch {
                                                        val res = if (editing != null) {
                                                            manager.updateAnnouncement(editing.id, announceTitle, announceBody)
                                                        } else {
                                                            manager.sendAdminBroadcast(announceTitle, announceBody)
                                                        }
                                                        adminStatus = res.fold(
                                                            onSuccess = {
                                                                editingAnnouncement = null
                                                                announceTitle = ""
                                                                announceBody = ""
                                                                if (editing != null) "Đã cập nhật thông báo!" else "Đã gửi thông báo tới toàn bộ người dùng!"
                                                            },
                                                            onFailure = { it.message ?: "Thao tác thất bại" },
                                                        )
                                                    }
                                                }
                                                .padding(vertical = 12.dp),
                                        ) {
                                            Text(
                                                text = if (editingAnnouncement != null) "Lưu thay đổi" else "Gửi thông báo toàn app",
                                                fontFamily = InterFontFamily,
                                                fontSize = 14.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = palette.onAccent,
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        if (adminSubTab == 1) {
                            item(key = "admin_user_search") {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(16.dp))
                                        .background(palette.cardBg)
                                        .border(1.dp, palette.hairline, RoundedCornerShape(16.dp))
                                        .padding(12.dp),
                                ) {
                                    OutlinedTextField(
                                        value = userSearch,
                                        onValueChange = { userSearch = it },
                                        label = { Text("Tìm username / tên hiển thị...") },
                                        singleLine = true,
                                        colors = fieldColors,
                                        modifier = Modifier.fillMaxWidth(),
                                    )
                                    Spacer(Modifier.height(8.dp))
                                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        CommunityTabChip("Tất cả", userFilter == 0, palette, Modifier.weight(1f)) { userFilter = 0 }
                                        CommunityTabChip("Admin", userFilter == 1, palette, Modifier.weight(1f)) { userFilter = 1 }
                                        CommunityTabChip("Đã khóa", userFilter == 2, palette, Modifier.weight(1f)) { userFilter = 2 }
                                    }
                                }
                            }

                            val filteredUsers = users.filter { u ->
                                val q = userSearch.trim()
                                val matchQuery = q.isBlank() ||
                                    u.username.contains(q, ignoreCase = true) ||
                                    u.displayName.contains(q, ignoreCase = true)
                                val matchFilter = when (userFilter) {
                                    1 -> u.isAdmin
                                    2 -> u.isBanned
                                    else -> true
                                }
                                matchQuery && matchFilter
                            }
                            items(filteredUsers, key = { "adm_${it.id}" }) { u ->
                                AdminUserManageCard(
                                    user = u,
                                    isSelf = u.id == session?.userId,
                                    palette = palette,
                                    onToggleAdmin = {
                                        val action = if (!u.isAdmin) "Cấp quyền Admin" else "Gỡ quyền Admin"
                                        pendingConfirm = Triple(action, "Xác nhận $action cho @${u.username}?") {
                                            scope.launch {
                                                val r = manager.adminSetRole(u.id, !u.isAdmin)
                                                adminStatus = r.fold(
                                                    onSuccess = { if (!u.isAdmin) "Đã cấp quyền Admin cho ${u.username}" else "Đã gỡ Admin của ${u.username}" },
                                                    onFailure = { it.message ?: "Lỗi cập nhật quyền" },
                                                )
                                            }
                                        }
                                    },
                                    onToggleBan = {
                                        val action = if (!u.isBanned) "Khóa tài khoản" else "Mở khóa tài khoản"
                                        pendingConfirm = Triple(action, "Xác nhận $action @${u.username}?") {
                                            scope.launch {
                                                val r = manager.adminSetBanned(u.id, !u.isBanned, if (!u.isBanned) "Tài khoản bị Admin tạm khóa." else "")
                                                adminStatus = r.fold(
                                                    onSuccess = { if (!u.isBanned) "Đã khóa ${u.username}" else "Đã mở khóa ${u.username}" },
                                                    onFailure = { it.message ?: "Lỗi khóa tài khoản" },
                                                )
                                            }
                                        }
                                    },
                                    onResetStats = {
                                        pendingConfirm = Triple("Reset giờ nghe", "Đặt lại tổng giờ nghe của @${u.username} về 0?") {
                                            scope.launch {
                                                val r = manager.adminResetUserStats(u.id)
                                                adminStatus = r.fold(
                                                    onSuccess = { "Đã đặt lại thời gian nghe của ${u.username}" },
                                                    onFailure = { it.message ?: "Lỗi đặt lại thống kê" },
                                                )
                                            }
                                        }
                                    },
                                )
                            }
                        }

                        if (adminSubTab == 2) {
                            item(key = "admin_remote_config") {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(18.dp))
                                        .background(palette.cardBg)
                                        .border(1.dp, palette.hairline, RoundedCornerShape(18.dp))
                                        .padding(14.dp),
                                ) {
                                    Text("Điều khiển Hệ thống từ xa", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = palette.titleText)
                                    Spacer(Modifier.height(8.dp))
                                    OutlinedTextField(
                                        value = cfgMinVersion,
                                        onValueChange = { cfgMinVersion = it },
                                        label = { Text("Phiên bản tối thiểu bắt cập nhật (vd: 2.3.0)") },
                                        singleLine = true,
                                        colors = fieldColors,
                                        modifier = Modifier.fillMaxWidth(),
                                    )
                                    Spacer(Modifier.height(8.dp))
                                    OutlinedTextField(
                                        value = cfgForceUrl,
                                        onValueChange = { cfgForceUrl = it },
                                        label = { Text("Link tải APK khi bắt cập nhật") },
                                        singleLine = true,
                                        colors = fieldColors,
                                        modifier = Modifier.fillMaxWidth(),
                                    )
                                    Spacer(Modifier.height(8.dp))
                                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text("Chế độ Bảo trì toàn app", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = palette.titleText)
                                            Text("Chặn người dùng thường vào app (Admin vẫn vào được)", fontSize = 11.sp, color = palette.mutedText)
                                        }
                                        Switch(checked = cfgMaintMode, onCheckedChange = { cfgMaintMode = it })
                                    }
                                    if (cfgMaintMode) {
                                        Spacer(Modifier.height(8.dp))
                                        OutlinedTextField(
                                            value = cfgMaintMsg,
                                            onValueChange = { cfgMaintMsg = it },
                                            label = { Text("Lời nhắn bảo trì") },
                                            colors = fieldColors,
                                            modifier = Modifier.fillMaxWidth(),
                                        )
                                    }
                                    Spacer(Modifier.height(10.dp))
                                    Box(
                                        contentAlignment = Alignment.Center,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(12.dp))
                                            .background(palette.accent)
                                            .clickable {
                                                scope.launch {
                                                    val r = manager.adminSaveRemoteConfig(cfgMinVersion, cfgForceUrl, cfgMaintMode, cfgMaintMsg)
                                                    adminStatus = r.fold(
                                                        onSuccess = { "Đã lưu cấu hình hệ thống!" },
                                                        onFailure = { it.message ?: "Lỗi lưu cấu hình" },
                                                    )
                                                }
                                            }
                                            .padding(vertical = 12.dp),
                                    ) {
                                        Text("Lưu cấu hình hệ thống", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = palette.onAccent)
                                    }
                                }
                            }

                            if (reports.isNotEmpty()) {
                                item(key = "admin_reports_header") {
                                    Text(
                                        text = "Báo lỗi bài hát từ người dùng (${reports.size})",
                                        fontFamily = InterFontFamily,
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = palette.warning,
                                    )
                                }
                                items(reports, key = { "rep_${it.id}" }) { rep ->
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(14.dp))
                                            .background(palette.cardBg)
                                            .border(1.dp, palette.warning.copy(alpha = 0.4f), RoundedCornerShape(14.dp))
                                            .padding(12.dp),
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = "${rep.title.ifBlank { rep.songId }} — ${rep.artist}",
                                                fontSize = 13.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = palette.titleText,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                            Text(
                                                text = "Lý do: ${rep.reason} · bởi ${rep.reporterUsername}",
                                                fontSize = 11.sp,
                                                color = palette.warning,
                                            )
                                        }
                                        Text(
                                            text = "Xong",
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = palette.accent,
                                            modifier = Modifier
                                                .clickable { scope.launch { manager.deleteReport(rep.id) } }
                                                .padding(horizontal = 8.dp, vertical = 4.dp),
                                        )
                                    }
                                }
                            }
                        }
                    }

                    if (session?.isAdmin != true || adminSubTab == 0) {
                        items(announcements, key = { it.id }) { ann ->
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(16.dp))
                                    .background(palette.cardBg)
                                    .border(
                                        width = if (ann.pinned) 1.2.dp else 1.dp,
                                        color = if (ann.pinned) palette.accent.copy(alpha = 0.65f) else palette.hairline,
                                        shape = RoundedCornerShape(16.dp),
                                    )
                                    .padding(14.dp),
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                                    if (ann.pinned) {
                                        Text(
                                            text = "GHIM",
                                            fontSize = 10.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = palette.onAccent,
                                            modifier = Modifier
                                                .clip(CircleShape)
                                                .background(palette.accent)
                                                .padding(horizontal = 6.dp, vertical = 2.dp),
                                        )
                                        Spacer(Modifier.width(6.dp))
                                    }
                                    Text(
                                        text = ann.title,
                                        fontFamily = InterFontFamily,
                                        fontSize = 15.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = palette.accent,
                                        modifier = Modifier.weight(1f),
                                    )
                                }
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    text = ann.message,
                                    fontFamily = InterFontFamily,
                                    fontSize = 13.sp,
                                    color = palette.bodyText,
                                )
                                Spacer(Modifier.height(8.dp))
                                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                                    Text(
                                        text = "Từ: ${ann.createdBy}",
                                        fontFamily = InterFontFamily,
                                        fontSize = 11.sp,
                                        color = palette.mutedText,
                                        modifier = Modifier.weight(1f),
                                    )
                                    if (session?.isAdmin == true) {
                                        Text(
                                            text = "Sửa",
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = palette.titleText,
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(8.dp))
                                                .background(palette.hairline)
                                                .clickable {
                                                    editingAnnouncement = ann
                                                    announceTitle = ann.title
                                                    announceBody = ann.message
                                                }
                                                .padding(horizontal = 8.dp, vertical = 4.dp),
                                        )
                                        Spacer(Modifier.width(6.dp))
                                        Text(
                                            text = if (ann.pinned) "Bỏ ghim" else "Ghim",
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = palette.accent,
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(8.dp))
                                                .background(palette.accent.copy(alpha = 0.14f))
                                                .clickable {
                                                    scope.launch { manager.togglePinAnnouncement(ann.id, ann.pinned) }
                                                }
                                                .padding(horizontal = 8.dp, vertical = 4.dp),
                                        )
                                        Spacer(Modifier.width(6.dp))
                                        Text(
                                            text = "Xóa",
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = palette.danger,
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(8.dp))
                                                .background(palette.danger.copy(alpha = 0.14f))
                                                .clickable {
                                                    pendingConfirm = Triple("Xóa thông báo", "Xóa vĩnh viễn thông báo #${ann.id}?") {
                                                        scope.launch { manager.deleteAnnouncement(ann.id) }
                                                    }
                                                }
                                                .padding(horizontal = 8.dp, vertical = 4.dp),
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
    }

    pendingConfirm?.let { (title, message, onConfirm) ->
        AlertDialog(
            onDismissRequest = { pendingConfirm = null },
            containerColor = palette.cardBg,
            titleContentColor = palette.titleText,
            textContentColor = palette.bodyText,
            title = { Text(title, fontFamily = InterFontFamily, fontWeight = FontWeight.Bold) },
            text = { Text(message, fontFamily = InterFontFamily) },
            confirmButton = {
                TextButton(onClick = {
                    pendingConfirm = null
                    onConfirm()
                }) {
                    Text("Xác nhận", color = palette.danger, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingConfirm = null }) {
                    Text("Hủy", color = palette.mutedText)
                }
            },
        )
    }

    if (showAuthDialog) {
        AuthDialog(
            palette = palette,
            googleEnabled = googleEnabled,
            onSignIn = { u, p -> manager.signIn(u, p) },
            onSignUp = { u, d, p -> manager.signUp(u, d, p) },
            onGoogleLogin = {
                runCatching {
                    val intent = android.content.Intent(
                        android.content.Intent.ACTION_VIEW,
                        android.net.Uri.parse(manager.googleOAuthUrl()),
                    )
                    context.startActivity(intent)
                }
                showAuthDialog = false
            },
            onDismiss = { showAuthDialog = false },
        )
    }

    if (showProfileEditDialog) {
        val cur = session
        val localDb = com.mochyy.mochymusic.LocalDatabase.current
        val localListenMs by localDb.totalListeningTimeMs().collectAsState(initial = 0L)
        val totalListenMs = maxOf(localListenMs, cur?.totalListenMs ?: 0L)
        com.mochyy.mochymusic.ui.component.ProfileEditDialog(
            initialName = localUsername.ifBlank { cur?.username.orEmpty() },
            initialPhoto = localProfilePic.ifBlank { cur?.avatarUrl.orEmpty() },
            initialFrameId = localAvatarFrame.takeIf { it.isNotBlank() && it != "none" } ?: cur?.avatarFrame ?: "none",
            googleAvatarFallback = cur?.avatarUrl.orEmpty(),
            totalListenMs = totalListenMs,
            isAdmin = cur?.isAdmin == true,
            onSave = { newName, newPhoto, newFrame ->
                manager.updateMyProfile(newName, newPhoto, newFrame)
            },
            onDismiss = { showProfileEditDialog = false },
        )
    }

    if (showCloudConfigDialog) {
        CloudSetupDialog(
            palette = palette,
            initialUrl = CloudConfig.url(context),
            initialKey = CloudConfig.anonKey(context),
            onSave = { url, key ->
                CloudConfig.saveRuntimeOverride(context, url, key)
                configured = CloudConfig.isConfigured(context)
                showCloudConfigDialog = false
                if (configured) scope.launch { manager.refreshFeed() }
            },
            onDismiss = { showCloudConfigDialog = false },
        )
    }
}

@Composable
private fun AdminUserManageCard(
    user: CommunityUserProfile,
    isSelf: Boolean,
    palette: DauXanhPalette,
    onToggleAdmin: () -> Unit,
    onToggleBan: () -> Unit,
    onResetStats: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(palette.cardBg)
            .border(
                1.dp,
                when {
                    user.isBanned -> palette.danger.copy(alpha = 0.6f)
                    user.isAdmin -> palette.accent.copy(alpha = 0.55f)
                    else -> palette.hairline
                },
                RoundedCornerShape(16.dp),
            )
            .padding(12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = user.displayName.ifBlank { user.username },
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        color = palette.titleText,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.width(6.dp))
                    if (user.isAdmin) {
                        Text(
                            "ADMIN",
                            fontSize = 9.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = palette.onAccent,
                            modifier = Modifier.clip(CircleShape).background(palette.accent).padding(horizontal = 6.dp, vertical = 1.dp),
                        )
                    }
                    if (user.isBanned) {
                        Spacer(Modifier.width(4.dp))
                        Text(
                            "ĐÃ KHÓA",
                            fontSize = 9.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = if (palette.danger.luminance() > 0.5f) Color(0xFF0E1411) else Color(0xFFFAFDFB),
                            modifier = Modifier.clip(CircleShape).background(palette.danger).padding(horizontal = 6.dp, vertical = 1.dp),
                        )
                    }
                }
                Text(
                    text = "@${user.username} · Nghe: ${formatListenDuration(user.totalListenMs)}",
                    fontSize = 11.sp,
                    color = palette.mutedText,
                )
            }
        }
        if (!isSelf) {
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = if (user.isAdmin) "Gỡ Admin" else "Cấp Admin",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    color = palette.accent,
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(palette.accent.copy(alpha = 0.14f))
                        .clickable(onClick = onToggleAdmin)
                        .padding(horizontal = 10.dp, vertical = 5.dp),
                )
                Text(
                    text = if (user.isBanned) "Mở khóa" else "Khóa acc",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    color = palette.danger,
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(palette.danger.copy(alpha = 0.14f))
                        .clickable(onClick = onToggleBan)
                        .padding(horizontal = 10.dp, vertical = 5.dp),
                )
                Text(
                    text = "Reset giờ",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    color = palette.mutedText,
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(palette.hairline)
                        .clickable(onClick = onResetStats)
                        .padding(horizontal = 10.dp, vertical = 5.dp),
                )
            }
        }
    }
}

@Composable
private fun CommunityTabChip(
    label: String,
    active: Boolean,
    palette: DauXanhPalette,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(if (active) palette.accent.copy(alpha = 0.20f) else palette.cardBg)
            .border(1.dp, if (active) palette.accent else palette.hairline, RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 9.dp, horizontal = 6.dp),
    ) {
        Text(
            text = label,
            fontFamily = InterFontFamily,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            color = if (active) palette.accent else palette.bodyText,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun UserListeningCard(
    user: CommunityUserProfile,
    palette: DauXanhPalette,
    onPlaySong: (String) -> Unit,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(palette.cardBg)
            .border(1.dp, palette.hairline, RoundedCornerShape(16.dp))
            .clickable(enabled = user.currentSongId.isNotBlank()) { onPlaySong(user.currentSongId) }
            .padding(12.dp),
    ) {
        val leadingImage = user.avatarUrl.ifBlank { user.currentSongCover }
        val frameTier = remember(user.avatarFrame) { com.mochyy.mochymusic.ui.component.AvatarFrameTier.fromId(user.avatarFrame) }
        com.mochyy.mochymusic.ui.component.FramedAvatar(
            photo = leadingImage.ifBlank { null },
            frameId = user.avatarFrame,
            size = 54.dp,
            fallbackText = user.displayName.ifBlank { user.username },
            placeholderBg = palette.accent.copy(alpha = 0.14f),
            placeholderTint = palette.accent,
        )
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = user.displayName.ifBlank { user.username },
                    fontFamily = InterFontFamily,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    color = if (user.isAdmin) palette.accent else palette.titleText,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (frameTier.level >= 7) {
                    Spacer(Modifier.width(5.dp))
                    Text(
                        frameTier.badge,
                        fontSize = 9.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = if (frameTier.accentColor.luminance() > 0.45f) Color(0xFF0E1411) else Color(0xFFF6FAF8),
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(frameTier.accentColor)
                            .padding(horizontal = 5.dp, vertical = 1.dp),
                    )
                }
                if (user.isAdmin) {
                    Spacer(Modifier.width(6.dp))
                    Text(
                        "ADMIN",
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        color = palette.onAccent,
                        modifier = Modifier.clip(CircleShape).background(palette.accent).padding(horizontal = 6.dp, vertical = 1.dp),
                    )
                }
            }
            Spacer(Modifier.height(2.dp))
            Text(
                text = if (user.currentSongTitle.isNotBlank()) {
                    val prefix = if (user.isPlaying) "Đang phát: " else "Vừa nghe: "
                    "$prefix${user.currentSongTitle} — ${user.currentSongArtist}"
                } else {
                    "Chưa phát bài nào"
                },
                fontFamily = InterFontFamily,
                fontSize = 12.sp,
                color = if (user.isPlaying) palette.accent else palette.bodyText,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = "Tổng thời gian nghe: ${formatListenDuration(user.totalListenMs)}",
                fontFamily = InterFontFamily,
                fontSize = 11.sp,
                color = palette.mutedText,
            )
        }
    }
}

@Composable
private fun TopSongStatCard(
    stat: SongPlayStat,
    palette: DauXanhPalette,
    onPlay: () -> Unit,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(palette.cardBg)
            .border(1.dp, palette.hairline, RoundedCornerShape(16.dp))
            .clickable(onClick = onPlay)
            .padding(12.dp),
    ) {
        AsyncImage(
            model = stat.cover.ifBlank { null },
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.size(48.dp).clip(RoundedCornerShape(10.dp)).background(palette.accent.copy(alpha = 0.14f)),
        )
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(stat.title, fontFamily = InterFontFamily, fontSize = 14.sp, fontWeight = FontWeight.Bold, color = palette.titleText, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(stat.artist, fontFamily = InterFontFamily, fontSize = 12.sp, color = palette.bodyText, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Column(horizontalAlignment = Alignment.End) {
            Text("${stat.playCount} lượt", fontFamily = InterFontFamily, fontSize = 12.sp, fontWeight = FontWeight.Bold, color = palette.accent)
            Text(formatListenDuration(stat.totalListenMs), fontFamily = InterFontFamily, fontSize = 11.sp, color = palette.mutedText)
        }
    }
}

private fun formatListenDuration(ms: Long): String {
    val totalMinutes = ms / 60_000L
    val hours = totalMinutes / 60L
    val minutes = totalMinutes % 60L
    return if (hours > 0) "${hours}g ${minutes}p" else "${minutes} phút"
}

@Composable
private fun AuthDialog(
    palette: DauXanhPalette,
    googleEnabled: Boolean,
    onSignIn: suspend (String, String) -> Result<*>,
    onSignUp: suspend (String, String, String) -> Result<*>,
    onGoogleLogin: () -> Unit,
    onDismiss: () -> Unit,
) {
    var isRegister by remember { mutableStateOf(false) }
    var username by remember { mutableStateOf("") }
    var displayName by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    val colors = OutlinedTextFieldDefaults.colors(
        focusedTextColor = palette.titleText,
        unfocusedTextColor = palette.titleText,
        focusedBorderColor = palette.accent,
        unfocusedBorderColor = palette.hairline,
    )

    val glassUi = com.mochyy.mochymusic.ui.component.rememberLiquidGlassUiConfig()
    Dialog(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(22.dp))
                .background(palette.elevatedCardBg.copy(alpha = if (glassUi.active) 0.90f else 1f))
                .then(com.mochyy.mochymusic.ui.component.liquidGlassModifier(glassUi, 22.dp))
                .border(1.dp, palette.accent.copy(alpha = 0.45f), RoundedCornerShape(22.dp))
                .padding(20.dp),
        ) {
            Text(
                text = if (isRegister) "Tạo tài khoản Đậu xanh" else "Đăng nhập Cộng đồng",
                fontFamily = InterFontFamily,
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold,
                color = palette.titleText,
            )
            Spacer(Modifier.height(12.dp))
            OutlinedTextField(
                value = username,
                onValueChange = { username = it },
                label = { Text("Tên đăng nhập hoặc Email") },
                singleLine = true,
                colors = colors,
                modifier = Modifier.fillMaxWidth(),
            )
            if (isRegister) {
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = displayName,
                    onValueChange = { displayName = it },
                    label = { Text("Tên hiển thị") },
                    singleLine = true,
                    colors = colors,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                value = password,
                onValueChange = { password = it },
                label = { Text("Mật khẩu (>= 6 ký tự)") },
                singleLine = true,
                visualTransformation = PasswordVisualTransformation(),
                colors = colors,
                modifier = Modifier.fillMaxWidth(),
            )
            error?.let {
                Spacer(Modifier.height(8.dp))
                Text(it, fontSize = 12.sp, color = palette.danger)
            }
            Spacer(Modifier.height(14.dp))
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(palette.accent)
                    .clickable(enabled = !busy) {
                        if (username.isBlank() || password.length < 6) {
                            error = "Nhập tên đăng nhập và mật khẩu tối thiểu 6 ký tự"
                            return@clickable
                        }
                        busy = true
                        error = null
                        scope.launch {
                            val res = if (isRegister) onSignUp(username, displayName, password) else onSignIn(username, password)
                            busy = false
                            res.onSuccess { onDismiss() }.onFailure { error = it.message ?: "Lỗi kết nối" }
                        }
                    }
                    .padding(vertical = 12.dp),
            ) {
                Text(
                    text = if (busy) "Đang xử lý..." else if (isRegister) "Đăng ký ngay" else "Đăng nhập",
                    fontWeight = FontWeight.Bold,
                    color = palette.onAccent,
                )
            }
            Spacer(Modifier.height(10.dp))
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(palette.cardBg)
                    .border(1.dp, palette.hairline, RoundedCornerShape(12.dp))
                    .clickable {
                        if (!googleEnabled) {
                            error = "Admin chưa bật Google OAuth trên Supabase — hãy dùng Tên + Mật khẩu."
                            return@clickable
                        }
                        onGoogleLogin()
                    }
                    .padding(vertical = 11.dp),
            ) {
                Text(
                    text = if (googleEnabled) "Tiếp tục với Google" else "Tiếp tục với Google (Chưa bật)",
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = if (googleEnabled) palette.titleText else palette.mutedText,
                )
            }
            Spacer(Modifier.height(10.dp))
            Text(
                text = if (isRegister) "Đã có tài khoản? Đăng nhập" else "Chưa có tài khoản? Tạo nhanh 5 giây",
                fontSize = 12.sp,
                color = palette.accent,
                modifier = Modifier.align(Alignment.CenterHorizontally).clickable { isRegister = !isRegister },
            )
        }
    }
}

@Composable
private fun CloudSetupDialog(
    palette: DauXanhPalette,
    initialUrl: String,
    initialKey: String,
    onSave: (String, String) -> Unit,
    onDismiss: () -> Unit,
) {
    var url by remember { mutableStateOf(initialUrl) }
    var key by remember { mutableStateOf(initialKey) }
    val colors = OutlinedTextFieldDefaults.colors(
        focusedTextColor = palette.titleText,
        unfocusedTextColor = palette.titleText,
        focusedBorderColor = palette.accent,
        unfocusedBorderColor = palette.hairline,
    )
    val glassUi = com.mochyy.mochymusic.ui.component.rememberLiquidGlassUiConfig()
    Dialog(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(22.dp))
                .background(palette.elevatedCardBg.copy(alpha = if (glassUi.active) 0.90f else 1f))
                .then(com.mochyy.mochymusic.ui.component.liquidGlassModifier(glassUi, 22.dp))
                .border(1.dp, palette.accent.copy(alpha = 0.45f), RoundedCornerShape(22.dp))
                .padding(20.dp),
        ) {
            Text("Cấu hình Supabase Cloud", fontSize = 17.sp, fontWeight = FontWeight.Bold, color = palette.titleText)
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                value = url,
                onValueChange = { url = it },
                label = { Text("Project URL (https://xxx.supabase.co)") },
                singleLine = true,
                colors = colors,
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                value = key,
                onValueChange = { key = it },
                label = { Text("Publishable Key") },
                colors = colors,
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(14.dp))
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(palette.accent)
                    .clickable { onSave(url, key) }
                    .padding(vertical = 12.dp),
            ) {
                Text("Lưu & Kết nối", fontWeight = FontWeight.Bold, color = palette.onAccent)
            }
        }
    }
}
