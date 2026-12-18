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
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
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
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.navigation.NavController
import coil3.compose.AsyncImage
import com.mochyy.mochymusic.LocalPlayerAwareWindowInsets
import com.mochyy.mochymusic.LocalPlayerConnection
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.community.CloudConfig
import com.mochyy.mochymusic.community.CommunityManager
import com.mochyy.mochymusic.community.CommunityUserProfile
import com.mochyy.mochymusic.community.SongPlayStat
import com.mochyy.mochymusic.playback.queues.YouTubeQueue
import com.mochyy.mochymusic.ui.theme.InterFontFamily
import com.mochyy.mochymusic.ui.theme.RoundedCornerShape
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

private val Emerald = Color(0xFF36DA7C)
private val CardBg = Color(0xFF141B17)

@Composable
fun CommunityScreen(navController: NavController) {
    val context = LocalContext.current
    val playerConnection = LocalPlayerConnection.current
    val scope = rememberCoroutineScope()
    val manager = remember(context) {
        EntryPointAccessors.fromApplication(context.applicationContext, CommunityEntryPoint::class.java).communityManager()
    }

    val session by manager.session.collectAsState()
    val users by manager.users.collectAsState()
    val topSongs by manager.topSongs.collectAsState()
    val announcements by manager.announcements.collectAsState()
    val reports by manager.reports.collectAsState()
    val isLoading by manager.isLoading.collectAsState()
    val onlineCount = remember(users) { manager.onlineUsersCount() }

    var configured by remember { mutableStateOf(CloudConfig.isConfigured(context)) }
    var showCloudConfigDialog by remember { mutableStateOf(false) }
    var showAuthDialog by remember { mutableStateOf(false) }
    var activeTab by remember { mutableIntStateOf(0) } // 0 = Live Users, 1 = Top Songs, 2 = Announcements/Admin

    var announceTitle by remember { mutableStateOf("") }
    var announceBody by remember { mutableStateOf("") }
    var adminStatus by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(configured) {
        if (configured) manager.refreshFeed()
    }

    val topBarPad = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val bottomPad = LocalPlayerAwareWindowInsets.current.asPaddingValues().calculateBottomPadding()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF0B0F0D)),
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
                    .size(38.dp)
                    .clip(CircleShape)
                    .background(Color.White.copy(alpha = 0.08f))
                    .clickable { navController.navigateUp() },
            ) {
                Icon(
                    painter = painterResource(R.drawable.arrow_back),
                    contentDescription = "Quay lại",
                    tint = Color.White,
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
                    color = Color.White,
                )
                Text(
                    text = if (configured) "$onlineCount đang online (5p) · ${users.size} thành viên" else "Chưa nối máy chủ Cloud",
                    fontFamily = InterFontFamily,
                    fontSize = 12.sp,
                    color = Emerald,
                )
            }
            Box(
                modifier = Modifier
                    .clip(CircleShape)
                    .background(if (session == null) Emerald else Color.White.copy(alpha = 0.1f))
                    .clickable {
                        if (!configured) showCloudConfigDialog = true
                        else if (session == null) showAuthDialog = true
                        else scope.launch { manager.refreshFeed() }
                    }
                    .padding(horizontal = 14.dp, vertical = 8.dp),
            ) {
                Text(
                    text = if (session == null) "Đăng nhập" else if (isLoading) "Đang tải..." else "Làm mới",
                    fontFamily = InterFontFamily,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    color = if (session == null) Color(0xFF0A140E) else Color.White,
                )
            }
        }

        // Tabs
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 6.dp),
        ) {
            CommunityTabChip("Mọi người (${users.size})", activeTab == 0, Modifier.weight(1f)) { activeTab = 0 }
            CommunityTabChip("Top bài Hot", activeTab == 1, Modifier.weight(1f)) { activeTab = 1 }
            CommunityTabChip(
                if (session?.isAdmin == true) "Quản trị Admin" else "Thông báo",
                activeTab == 2,
                Modifier.weight(1f),
            ) { activeTab = 2 }
        }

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
                            .background(CardBg)
                            .border(1.dp, Emerald.copy(alpha = 0.35f), RoundedCornerShape(18.dp))
                            .padding(16.dp),
                    ) {
                        Text(
                            text = "Cần kết nối Supabase Cloud (Miễn phí)",
                            fontFamily = InterFontFamily,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold,
                            color = Emerald,
                        )
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = "Để nhiều điện thoại thấy nhau đang nghe bài gì, đếm tổng user và Admin gửi thông báo hàng loạt, hãy tạo project Supabase miễn phí và chạy file supabase_schema.sql trong repo, sau đó gắn URL + Anon Key.",
                            fontFamily = InterFontFamily,
                            fontSize = 13.sp,
                            color = Color.White.copy(alpha = 0.78f),
                        )
                        Spacer(Modifier.height(12.dp))
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(Emerald)
                                .clickable { showCloudConfigDialog = true }
                                .padding(vertical = 11.dp),
                        ) {
                            Text(
                                text = "Nhập thử Supabase URL & Key trên máy này",
                                fontFamily = InterFontFamily,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold,
                                color = Color(0xFF0A140E),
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
                            .background(Color(0xFF17241C))
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = if (cur.isAdmin) "Admin: ${cur.username}" else "Đang đăng nhập: ${cur.username}",
                                fontFamily = InterFontFamily,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (cur.isAdmin) Emerald else Color.White,
                            )
                            Text(
                                text = "Hoạt động nghe nhạc của bạn đang chia sẻ công khai với cộng đồng",
                                fontFamily = InterFontFamily,
                                fontSize = 11.sp,
                                color = Color.White.copy(alpha = 0.65f),
                            )
                        }
                        Text(
                            text = "Đăng xuất",
                            fontFamily = InterFontFamily,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = Color(0xFFFF6B6B),
                            modifier = Modifier
                                .clickable { manager.signOut() }
                                .padding(horizontal = 8.dp, vertical = 4.dp),
                        )
                    }
                }
            }

            when (activeTab) {
                0 -> {
                    if (isLoading && users.isEmpty()) {
                        item(key = "loading_users") {
                            Box(Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
                                CircularProgressIndicator(color = Emerald)
                            }
                        }
                    }
                    items(users, key = { it.id }) { user ->
                        UserListeningCard(user = user) { songId ->
                            if (songId.isNotBlank()) {
                                playerConnection?.playQueue(YouTubeQueue.radio(songId))
                            }
                        }
                    }
                }

                1 -> {
                    items(topSongs, key = { it.songId }) { stat ->
                        TopSongStatCard(stat = stat) {
                            if (stat.songId.isNotBlank()) {
                                playerConnection?.playQueue(YouTubeQueue.radio(stat.songId))
                            }
                        }
                    }
                }

                2 -> {
                    if (session?.isAdmin == true) {
                        item(key = "admin_panel") {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(18.dp))
                                    .background(CardBg)
                                    .border(1.dp, Emerald.copy(alpha = 0.45f), RoundedCornerShape(18.dp))
                                    .padding(16.dp),
                            ) {
                                Text(
                                    text = "Bảng điều khiển Admin",
                                    fontFamily = InterFontFamily,
                                    fontSize = 16.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = Emerald,
                                )
                                Spacer(Modifier.height(6.dp))
                                val totalMin = users.sumOf { it.totalListenMs } / 60_000L
                                val playingCount = users.count { it.isPlaying }
                                Text(
                                    text = "Tổng user: ${users.size} · Online 5p: $onlineCount · Đang phát: $playingCount · Tổng phút: $totalMin phút",
                                    fontFamily = InterFontFamily,
                                    fontSize = 13.sp,
                                    color = Color.White,
                                )
                                Spacer(Modifier.height(14.dp))
                                OutlinedTextField(
                                    value = announceTitle,
                                    onValueChange = { announceTitle = it },
                                    label = { Text("Tiêu đề thông báo") },
                                    singleLine = true,
                                    colors = OutlinedTextFieldDefaults.colors(
                                        focusedTextColor = Color.White,
                                        unfocusedTextColor = Color.White,
                                        focusedBorderColor = Emerald,
                                        unfocusedBorderColor = Color.White.copy(alpha = 0.25f),
                                    ),
                                    modifier = Modifier.fillMaxWidth(),
                                )
                                Spacer(Modifier.height(8.dp))
                                OutlinedTextField(
                                    value = announceBody,
                                    onValueChange = { announceBody = it },
                                    label = { Text("Nội dung gửi cho tất cả người dùng") },
                                    minLines = 3,
                                    colors = OutlinedTextFieldDefaults.colors(
                                        focusedTextColor = Color.White,
                                        unfocusedTextColor = Color.White,
                                        focusedBorderColor = Emerald,
                                        unfocusedBorderColor = Color.White.copy(alpha = 0.25f),
                                    ),
                                    modifier = Modifier.fillMaxWidth(),
                                )
                                Spacer(Modifier.height(12.dp))
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(Emerald)
                                        .clickable {
                                            if (announceTitle.isBlank() || announceBody.isBlank()) {
                                                adminStatus = "Nhập đủ tiêu đề và nội dung trước khi gửi"
                                                return@clickable
                                            }
                                            adminStatus = "Đang gửi thông báo..."
                                            scope.launch {
                                                val res = manager.sendAdminBroadcast(announceTitle, announceBody)
                                                adminStatus = res.fold(
                                                    onSuccess = {
                                                        announceTitle = ""
                                                        announceBody = ""
                                                        "Đã gửi thông báo tới tất cả người dùng!"
                                                    },
                                                    onFailure = { it.message ?: "Gửi thất bại" },
                                                )
                                            }
                                        }
                                        .padding(vertical = 12.dp),
                                ) {
                                    Text(
                                        text = "Gửi thông báo tới mọi người dùng",
                                        fontFamily = InterFontFamily,
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = Color(0xFF0A140E),
                                    )
                                }
                                adminStatus?.let { msg ->
                                    Spacer(Modifier.height(8.dp))
                                    Text(msg, fontSize = 12.sp, color = Emerald)
                                }
                            }
                        }
                    }

                    items(announcements, key = { it.id }) { ann ->
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(16.dp))
                                .background(CardBg)
                                .border(
                                    width = if (ann.pinned) 1.dp else 0.dp,
                                    color = if (ann.pinned) Emerald.copy(alpha = 0.65f) else Color.Transparent,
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
                                        color = Color(0xFF0A140E),
                                        modifier = Modifier
                                            .clip(CircleShape)
                                            .background(Emerald)
                                            .padding(horizontal = 6.dp, vertical = 2.dp),
                                    )
                                    Spacer(Modifier.width(6.dp))
                                }
                                Text(
                                    text = ann.title,
                                    fontFamily = InterFontFamily,
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = Emerald,
                                    modifier = Modifier.weight(1f),
                                )
                            }
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = ann.message,
                                fontFamily = InterFontFamily,
                                fontSize = 13.sp,
                                color = Color.White,
                            )
                            Spacer(Modifier.height(8.dp))
                            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                                Text(
                                    text = "Từ: ${ann.createdBy}",
                                    fontFamily = InterFontFamily,
                                    fontSize = 11.sp,
                                    color = Color.White.copy(alpha = 0.55f),
                                    modifier = Modifier.weight(1f),
                                )
                                if (session?.isAdmin == true) {
                                    Text(
                                        text = if (ann.pinned) "Bỏ ghim" else "Ghim",
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = Emerald,
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(8.dp))
                                            .background(Emerald.copy(alpha = 0.14f))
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
                                        color = Color(0xFFFF6B6B),
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(8.dp))
                                            .background(Color(0xFFFF6B6B).copy(alpha = 0.14f))
                                            .clickable {
                                                scope.launch { manager.deleteAnnouncement(ann.id) }
                                            }
                                            .padding(horizontal = 8.dp, vertical = 4.dp),
                                    )
                                }
                            }
                        }
                    }

                    if (session?.isAdmin == true && reports.isNotEmpty()) {
                        item(key = "admin_reports_header") {
                            Spacer(Modifier.height(6.dp))
                            Text(
                                text = "Báo lỗi từ người dùng (${reports.size})",
                                fontFamily = InterFontFamily,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Bold,
                                color = Color(0xFFFFB74D),
                            )
                        }
                        items(reports, key = { "rep_${it.id}" }) { rep ->
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(Color(0xFF1E1914))
                                    .border(1.dp, Color(0xFFFFB74D).copy(alpha = 0.35f), RoundedCornerShape(14.dp))
                                    .padding(12.dp),
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "${rep.title.ifBlank { rep.songId }} — ${rep.artist}",
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = Color.White,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        text = "Lý do: ${rep.reason} · bởi ${rep.reporterUsername}",
                                        fontSize = 11.sp,
                                        color = Color(0xFFFFB74D),
                                    )
                                }
                                Text(
                                    text = "Xong",
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = Emerald,
                                    modifier = Modifier
                                        .clickable { scope.launch { manager.deleteReport(rep.id) } }
                                        .padding(horizontal = 8.dp, vertical = 4.dp),
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (showAuthDialog) {
        AuthDialog(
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

    if (showCloudConfigDialog) {
        CloudSetupDialog(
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
private fun CommunityTabChip(
    label: String,
    active: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(if (active) Emerald.copy(alpha = 0.22f) else CardBg)
            .border(1.dp, if (active) Emerald else Color.White.copy(alpha = 0.1f), RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 9.dp, horizontal = 6.dp),
    ) {
        Text(
            text = label,
            fontFamily = InterFontFamily,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            color = if (active) Emerald else Color.White.copy(alpha = 0.85f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun UserListeningCard(
    user: CommunityUserProfile,
    onPlaySong: (String) -> Unit,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(CardBg)
            .clickable(enabled = user.currentSongId.isNotBlank()) { onPlaySong(user.currentSongId) }
            .padding(12.dp),
    ) {
        if (user.currentSongCover.isNotBlank()) {
            AsyncImage(
                model = user.currentSongCover,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.size(48.dp).clip(RoundedCornerShape(10.dp)),
            )
        } else {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier.size(48.dp).clip(RoundedCornerShape(10.dp)).background(Color(0xFF1F2D24)),
            ) {
                Icon(painterResource(R.drawable.person), contentDescription = null, tint = Emerald, modifier = Modifier.size(22.dp))
            }
        }
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = user.displayName.ifBlank { user.username },
                    fontFamily = InterFontFamily,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    color = if (user.isAdmin) Emerald else Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (user.isAdmin) {
                    Spacer(Modifier.width(6.dp))
                    Text("ADMIN", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = Color(0xFF0A140E),
                        modifier = Modifier.clip(CircleShape).background(Emerald).padding(horizontal = 6.dp, vertical = 1.dp))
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
                color = if (user.isPlaying) Emerald else Color.White.copy(alpha = 0.68f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = "Tổng thời gian nghe: ${formatListenDuration(user.totalListenMs)}",
                fontFamily = InterFontFamily,
                fontSize = 11.sp,
                color = Color.White.copy(alpha = 0.48f),
            )
        }
    }
}

@Composable
private fun TopSongStatCard(
    stat: SongPlayStat,
    onPlay: () -> Unit,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(CardBg)
            .clickable(onClick = onPlay)
            .padding(12.dp),
    ) {
        AsyncImage(
            model = stat.cover.ifBlank { null },
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.size(48.dp).clip(RoundedCornerShape(10.dp)).background(Color(0xFF1F2D24)),
        )
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(stat.title, fontFamily = InterFontFamily, fontSize = 14.sp, fontWeight = FontWeight.Bold, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(stat.artist, fontFamily = InterFontFamily, fontSize = 12.sp, color = Color.White.copy(alpha = 0.68f), maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Column(horizontalAlignment = Alignment.End) {
            Text("${stat.playCount} lượt", fontFamily = InterFontFamily, fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Emerald)
            Text(formatListenDuration(stat.totalListenMs), fontFamily = InterFontFamily, fontSize = 11.sp, color = Color.White.copy(alpha = 0.52f))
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

    Dialog(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(22.dp))
                .background(Color(0xFF121814))
                .border(1.dp, Emerald.copy(alpha = 0.45f), RoundedCornerShape(22.dp))
                .padding(20.dp),
        ) {
            Text(
                text = if (isRegister) "Tạo tài khoản Đậu xanh" else "Đăng nhập Cộng đồng",
                fontFamily = InterFontFamily,
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold,
                color = Color.White,
            )
            Spacer(Modifier.height(12.dp))
            OutlinedTextField(
                value = username,
                onValueChange = { username = it },
                label = { Text("Tên đăng nhập hoặc Email Admin") },
                singleLine = true,
                colors = OutlinedTextFieldDefaults.colors(focusedTextColor = Color.White, unfocusedTextColor = Color.White, focusedBorderColor = Emerald),
                modifier = Modifier.fillMaxWidth(),
            )
            if (isRegister) {
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = displayName,
                    onValueChange = { displayName = it },
                    label = { Text("Tên hiển thị") },
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(focusedTextColor = Color.White, unfocusedTextColor = Color.White, focusedBorderColor = Emerald),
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
                colors = OutlinedTextFieldDefaults.colors(focusedTextColor = Color.White, unfocusedTextColor = Color.White, focusedBorderColor = Emerald),
                modifier = Modifier.fillMaxWidth(),
            )
            error?.let {
                Spacer(Modifier.height(8.dp))
                Text(it, fontSize = 12.sp, color = Color(0xFFFF6B6B))
            }
            Spacer(Modifier.height(14.dp))
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(Emerald)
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
                    color = Color(0xFF0A140E),
                )
            }
            Spacer(Modifier.height(10.dp))
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color.White.copy(alpha = 0.10f))
                    .border(1.dp, Color.White.copy(alpha = 0.22f), RoundedCornerShape(12.dp))
                    .clickable(onClick = onGoogleLogin)
                    .padding(vertical = 11.dp),
            ) {
                Text(
                    text = "Tiếp tục với Google",
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = Color.White,
                )
            }
            Spacer(Modifier.height(10.dp))
            Text(
                text = if (isRegister) "Đã có tài khoản? Đăng nhập" else "Chưa có tài khoản? Tạo nhanh 5 giây",
                fontSize = 12.sp,
                color = Emerald,
                modifier = Modifier.align(Alignment.CenterHorizontally).clickable { isRegister = !isRegister },
            )
        }
    }
}

@Composable
private fun CloudSetupDialog(
    initialUrl: String,
    initialKey: String,
    onSave: (String, String) -> Unit,
    onDismiss: () -> Unit,
) {
    var url by remember { mutableStateOf(initialUrl) }
    var key by remember { mutableStateOf(initialKey) }
    Dialog(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(22.dp))
                .background(Color(0xFF121814))
                .border(1.dp, Emerald.copy(alpha = 0.45f), RoundedCornerShape(22.dp))
                .padding(20.dp),
        ) {
            Text("Cấu hình Supabase Cloud", fontSize = 17.sp, fontWeight = FontWeight.Bold, color = Color.White)
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                value = url,
                onValueChange = { url = it },
                label = { Text("Project URL (https://xxx.supabase.co)") },
                singleLine = true,
                colors = OutlinedTextFieldDefaults.colors(focusedTextColor = Color.White, unfocusedTextColor = Color.White, focusedBorderColor = Emerald),
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                value = key,
                onValueChange = { key = it },
                label = { Text("Anon Public Key") },
                colors = OutlinedTextFieldDefaults.colors(focusedTextColor = Color.White, unfocusedTextColor = Color.White, focusedBorderColor = Emerald),
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(14.dp))
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(Emerald)
                    .clickable { onSave(url, key) }
                    .padding(vertical = 12.dp),
            ) {
                Text("Lưu & Kết nối", fontWeight = FontWeight.Bold, color = Color(0xFF0A140E))
            }
        }
    }
}
