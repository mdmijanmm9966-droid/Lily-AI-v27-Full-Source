package com.lily.assistant

import android.content.Context
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import org.json.JSONObject
import org.json.JSONArray
import org.webrtc.*
import java.util.concurrent.TimeUnit

/** WebSocket signaling client. A compatible signaling server URL and authenticated user ID are required. */
object FriendCircleSignal {
    private val http = OkHttpClient.Builder().pingInterval(20, TimeUnit.SECONDS).build()
    @Volatile private var socket: WebSocket? = null
    val events = mutableStateListOf<String>()
    val incomingInvite = mutableStateOf("")
    val onlineUsers = mutableStateListOf<String>()
    @Volatile var connected = false
        private set
    @Volatile var selfId = ""
        private set

    fun connect(url: String, userId: String, token: String = "") {
        require(url.startsWith("wss://")) { "Signaling URL must use secure wss://" }
        require(userId.isNotBlank()) { "User ID is required" }
        socket?.close(1000, "reconnect")
        selfId = userId.trim()
        val req = Request.Builder().url(url).header("X-Lily-User", selfId).apply {
            if (token.isNotBlank()) header("Authorization", "Bearer $token")
        }.build()
        socket = http.newWebSocket(req, object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                connected = true
                add("Connected as $selfId")
                send(JSONObject().put("type", "presence").put("userId", selfId))
            }
            override fun onMessage(webSocket: WebSocket, text: String) {
                add(text)
                try {
                    val msg = JSONObject(text)
                    when (msg.optString("type")) {
                        "online_users" -> { onlineUsers.clear(); val a = msg.optJSONArray("users") ?: JSONArray(); for (i in 0 until a.length()) onlineUsers.add(a.optString(i)) }
                        "presence_update" -> { val id = msg.optString("userId"); if (msg.optBoolean("online")) { if (id.isNotBlank() && id != selfId && id !in onlineUsers) onlineUsers.add(id) } else onlineUsers.remove(id) }
                    }
                    FriendCircleRtc.onSignal(msg)
                } catch (_: Exception) {}
            }
            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) { connected = false; add("Disconnected: $reason") }
            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) { connected = false; add("Connection error: ${t.message}") }
        })
    }
    fun send(payload: JSONObject): Boolean = socket?.send(payload.toString()) ?: false
    fun refreshOnline() = send(JSONObject().put("type", "online_list").put("from", selfId))
    fun invitePrivate(targetId: String) = send(JSONObject().put("type", "private_invite").put("from", selfId).put("to", targetId))
    fun joinGroup(roomId: String) = send(JSONObject().put("type", "join_group").put("from", selfId).put("room", roomId))
    fun sendSignal(to: String, type: String, data: JSONObject) = send(JSONObject().put("type", type).put("from", selfId).put("to", to).put("data", data))
    fun close() { socket?.close(1000, "user closed"); socket = null; connected = false; onlineUsers.clear(); incomingInvite.value = "" }
    private fun add(s: String) { synchronized(events) { events.add(s); if (events.size > 200) events.removeAt(0) } }
}

/** Private one-to-one call lifecycle. Group room membership is signaled separately to the server. */
object FriendCircleRtc {
    @Volatile private var appContext: Context? = null
    @Volatile private var peer: LilyWebRtcPeer? = null
    @Volatile private var remoteId: String = ""
    @Volatile private var accepted = false
    @Volatile private var pendingOffer: String? = null
    @Volatile private var currentRoom: String = ""
    private val groupPeers = java.util.concurrent.ConcurrentHashMap<String, LilyWebRtcPeer>()
    private val groupOffersSent = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()
    private val pendingIce = java.util.concurrent.CopyOnWriteArrayList<JSONObject>()

    fun inviteAndCall(context: Context, targetId: String) {
        appContext = context.applicationContext
        remoteId = targetId
        accepted = true
        FriendCircleSignal.invitePrivate(targetId)
        ensurePeer().createOffer()
    }
    fun acceptInvite(context: Context) {
        appContext = context.applicationContext
        remoteId = FriendCircleSignal.incomingInvite.value
        accepted = true
        FriendCircleSignal.incomingInvite.value = ""
        val offer = pendingOffer
        if (offer != null) { ensurePeer().acceptOffer(offer); pendingOffer = null }
    }
    fun joinGroup(context: Context, roomId: String) {
        appContext = context.applicationContext
        if (currentRoom.isNotBlank() && currentRoom != roomId) leaveGroup()
        currentRoom = roomId
        FriendCircleSignal.joinGroup(roomId)
    }
    fun leaveGroup() {
        if (currentRoom.isNotBlank()) FriendCircleSignal.send(JSONObject().put("type", "leave_group").put("from", FriendCircleSignal.selfId).put("room", currentRoom))
        groupPeers.values.forEach { try { it.close() } catch (_: Exception) {} }
        groupPeers.clear(); groupOffersSent.clear(); currentRoom = ""
    }
    private fun groupPeer(id: String): LilyWebRtcPeer = groupPeers[id] ?: run {
        val c = appContext ?: error("No app context")
        LilyWebRtcPeer(c, id) { kind, data -> FriendCircleSignal.sendSignal(id, kind, data) }.also { p ->
            p.setMuted(true) // group room starts in push-to-talk mode
            groupPeers[id] = p
            pendingIce.filter { it.optString("from") == id }.forEach { p.addRemoteIce(it.optString("sdp"), it.optString("mid"), it.optInt("line")) }
            pendingIce.removeAll { it.optString("from") == id }
        }
    }
    fun onSignal(message: JSONObject) {
        val type = message.optString("type")
        val from = message.optString("from")
        val data = message.optJSONObject("data") ?: message
        when (type) {
            "group_participants" -> {
                val members = data.optJSONArray("members") ?: message.optJSONArray("members") ?: JSONArray()
                for (i in 0 until members.length()) {
                    val member = members.optString(i)
                    if (member.isNotBlank() && member != FriendCircleSignal.selfId) {
                        val p = groupPeer(member)
                        // Deterministic offerer election avoids simultaneous-offer glare in a room mesh.
                        if (FriendCircleSignal.selfId < member && groupOffersSent.add(member)) p.createOffer()
                    }
                }
            }
            "private_invite" -> FriendCircleSignal.incomingInvite.value = from
            "offer" -> {
                if (from.isBlank()) return
                val sdp = data.optString("sdp")
                if (currentRoom.isNotBlank()) groupPeer(from).acceptOffer(sdp)
                else {
                    remoteId = from
                    if (accepted) ensurePeer().acceptOffer(sdp) else { pendingOffer = sdp; FriendCircleSignal.incomingInvite.value = from }
                }
            }
            "answer" -> {
                groupPeers[from]?.acceptAnswer(data.optString("sdp"))
                if (from == remoteId) peer?.acceptAnswer(data.optString("sdp"))
            }
            "ice" -> {
                val p = groupPeers[from] ?: if (from == remoteId) peer else null
                if (p == null) pendingIce.add(JSONObject().put("from", from).put("sdp", data.optString("sdp")).put("mid", data.optString("mid")).put("line", data.optInt("line")))
                else p.addRemoteIce(data.optString("sdp"), data.optString("mid"), data.optInt("line"))
            }
            "hangup", "group_member_left" -> {
                groupPeers.remove(from)?.let { try { it.close() } catch (_: Exception) {} }
                groupOffersSent.remove(from)
                if (from == remoteId) hangup(notifyRemote = false)
            }
        }
    }
    private fun ensurePeer(): LilyWebRtcPeer {
        peer?.let { return it }
        val c = appContext ?: error("No app context")
        val id = remoteId.ifBlank { error("No remote user selected") }
        return LilyWebRtcPeer(c, id) { kind, data -> FriendCircleSignal.sendSignal(id, kind, data) }.also { p ->
            peer = p
            pendingIce.forEach { p.addRemoteIce(it.optString("sdp"), it.optString("mid"), it.optInt("line")) }
            pendingIce.clear()
        }
    }
    fun setMuted(muted: Boolean) {
        peer?.setMuted(muted)
        groupPeers.values.forEach { it.setMuted(muted) }
    }
    fun hangup(notifyRemote: Boolean = true) {
        val id = remoteId
        if (notifyRemote && id.isNotBlank()) FriendCircleSignal.send(JSONObject().put("type", "hangup").put("from", FriendCircleSignal.selfId).put("to", id))
        try { peer?.close() } catch (_: Exception) {}
        peer = null; remoteId = ""; accepted = false; pendingOffer = null; pendingIce.clear()
    }
}

private object LilyRtcFactory {
    @Volatile private var instance: PeerConnectionFactory? = null
    fun get(context: Context): PeerConnectionFactory = instance ?: synchronized(this) {
        instance ?: run {
            PeerConnectionFactory.initialize(PeerConnectionFactory.InitializationOptions.builder(context.applicationContext).createInitializationOptions())
            PeerConnectionFactory.builder().createPeerConnectionFactory().also { instance = it }
        }
    }
}

/** Audio-only WebRTC peer. Signaling messages are relayed by FriendCircleSignal's configured server. */
class LilyWebRtcPeer(private val context: Context, private val peerId: String, private val emit: (String, JSONObject) -> Unit) {
    private val factory: PeerConnectionFactory
    private val connection: PeerConnection
    private val audioSource: AudioSource
    private val audioTrack: AudioTrack

    init {
        factory = LilyRtcFactory.get(context)
        audioSource = factory.createAudioSource(MediaConstraints())
        audioTrack = factory.createAudioTrack("lily-audio-$peerId", audioSource).also { it.setEnabled(true) }
        val ice = listOf(PeerConnection.IceServer.builder("stun:stun.l.google.com:19302").createIceServer())
        val config = PeerConnection.RTCConfiguration(ice).apply { sdpSemantics = PeerConnection.SdpSemantics.UNIFIED_PLAN }
        connection = factory.createPeerConnection(config, object : PeerConnection.Observer {
            override fun onSignalingChange(state: PeerConnection.SignalingState) {}
            override fun onIceConnectionChange(state: PeerConnection.IceConnectionState) { FriendCircleSignal.events.add("Peer $peerId ICE: ${state.name}") }
            override fun onIceConnectionReceivingChange(receiving: Boolean) {}
            override fun onIceGatheringChange(state: PeerConnection.IceGatheringState) {}
            override fun onIceCandidate(candidate: IceCandidate) { emit("ice", JSONObject().put("sdp", candidate.sdp).put("mid", candidate.sdpMid).put("line", candidate.sdpMLineIndex)) }
            override fun onIceCandidatesRemoved(candidates: Array<IceCandidate>) {}
            override fun onAddStream(stream: MediaStream) {}
            override fun onRemoveStream(stream: MediaStream) {}
            override fun onDataChannel(channel: DataChannel) {}
            override fun onRenegotiationNeeded() {}
            override fun onAddTrack(receiver: RtpReceiver, streams: Array<MediaStream>) {}
            override fun onTrack(transceiver: RtpTransceiver) {}
        }) ?: error("Could not create WebRTC peer connection")
        connection.addTrack(audioTrack, listOf("lily-audio-stream"))
    }

    fun createOffer() {
        connection.createOffer(object : SdpObserver {
            override fun onCreateSuccess(desc: SessionDescription) {
                connection.setLocalDescription(object : SdpObserver {
                    override fun onCreateSuccess(value: SessionDescription) {}
                    override fun onSetSuccess() { emit("offer", JSONObject().put("type", desc.type.canonicalForm()).put("sdp", desc.description)) }
                    override fun onCreateFailure(error: String) { FriendCircleSignal.events.add("WebRTC error: $error") }
                    override fun onSetFailure(error: String) { FriendCircleSignal.events.add("WebRTC error: $error") }
                }, desc)
            }
            override fun onSetSuccess() {}
            override fun onCreateFailure(error: String) { FriendCircleSignal.events.add("WebRTC error: $error") }
            override fun onSetFailure(error: String) { FriendCircleSignal.events.add("WebRTC error: $error") }
        }, MediaConstraints())
    }

    fun acceptOffer(sdp: String) {
        val remote = SessionDescription(SessionDescription.Type.OFFER, sdp)
        connection.setRemoteDescription(NoopSdpObserver, remote)
        connection.createAnswer(object : SdpObserver {
            override fun onCreateSuccess(desc: SessionDescription) {
                connection.setLocalDescription(object : SdpObserver {
                    override fun onCreateSuccess(value: SessionDescription) {}
                    override fun onSetSuccess() { emit("answer", JSONObject().put("type", desc.type.canonicalForm()).put("sdp", desc.description)) }
                    override fun onCreateFailure(error: String) { FriendCircleSignal.events.add("WebRTC error: $error") }
                    override fun onSetFailure(error: String) { FriendCircleSignal.events.add("WebRTC error: $error") }
                }, desc)
            }
            override fun onSetSuccess() {}
            override fun onCreateFailure(error: String) { FriendCircleSignal.events.add("WebRTC error: $error") }
            override fun onSetFailure(error: String) { FriendCircleSignal.events.add("WebRTC error: $error") }
        }, MediaConstraints())
    }

    fun acceptAnswer(sdp: String) = connection.setRemoteDescription(NoopSdpObserver, SessionDescription(SessionDescription.Type.ANSWER, sdp))
    fun addRemoteIce(sdp: String, mid: String?, line: Int) = connection.addIceCandidate(IceCandidate(mid, line, sdp))
    fun setMuted(muted: Boolean) { audioTrack.setEnabled(!muted) }
    fun close() { audioTrack.setEnabled(false); connection.close(); audioTrack.dispose(); audioSource.dispose() }

    private object NoopSdpObserver : SdpObserver {
        override fun onCreateSuccess(desc: SessionDescription) {}
        override fun onSetSuccess() {}
        override fun onCreateFailure(error: String) {}
        override fun onSetFailure(error: String) {}
    }
}

@Composable
fun FriendCircleScreen(onClose: () -> Unit) {
    val ctx = LocalContext.current
    var endpoint by remember { mutableStateOf(Prefs.get(ctx, "friends_signal_url")) }
    var user by remember { mutableStateOf(Prefs.get(ctx, "friends_user_id")) }
    var token by remember { mutableStateOf("") }
    var target by remember { mutableStateOf("") }
    var room by remember { mutableStateOf("") }
    var connected by remember { mutableStateOf(FriendCircleSignal.connected) }
    val events = FriendCircleSignal.events
    Column(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text("Friend Circle", style = MaterialTheme.typography.headlineSmall)
            TextButton(onClick = onClose) { Text("Back") }
        }
        OutlinedTextField(endpoint, { endpoint = it }, label = { Text("Signaling server URL (wss://…)") }, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(user, { user = it }, label = { Text("Your unique user ID") }, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(token, { token = it }, label = { Text("Access token (optional)") }, modifier = Modifier.fillMaxWidth())
        Button(onClick = {
            try { Prefs.put(ctx, "friends_signal_url", endpoint.trim()); Prefs.put(ctx, "friends_user_id", user.trim()); FriendCircleSignal.connect(endpoint.trim(), user.trim(), token); connected = true }
            catch (e: Exception) { FriendCircleSignal.events.add("${e.message}") }
        }, modifier = Modifier.fillMaxWidth()) { Text(if (connected) "Reconnect" else "Connect") }
        Text(if (FriendCircleSignal.connected) "🟢 Online" else "⚪ Offline")
        OutlinedButton(enabled = FriendCircleSignal.connected, onClick = { FriendCircleSignal.refreshOnline() }, modifier = Modifier.fillMaxWidth()) { Text("Refresh online friends") }
        if (FriendCircleSignal.onlineUsers.isNotEmpty()) Text("Online: ${FriendCircleSignal.onlineUsers.joinToString()}")
        OutlinedTextField(target, { target = it }, label = { Text("Friend's exact user ID") }, modifier = Modifier.fillMaxWidth())
        Button(enabled = FriendCircleSignal.connected && target.isNotBlank(), onClick = {
            try { FriendCircleRtc.inviteAndCall(ctx, target.trim()) } catch (e: Exception) { FriendCircleSignal.events.add("Call failed: ${e.message}") }
        }, modifier = Modifier.fillMaxWidth()) { Text("Start private voice call") }
        if (FriendCircleSignal.incomingInvite.value.isNotBlank()) {
            Text("Incoming call from: ${FriendCircleSignal.incomingInvite.value}")
            Button(onClick = { try { FriendCircleRtc.acceptInvite(ctx) } catch (e: Exception) { FriendCircleSignal.events.add("Accept failed: ${e.message}") } }, modifier = Modifier.fillMaxWidth()) { Text("Accept private call") }
        }
        OutlinedButton(onClick = { FriendCircleRtc.hangup() }, modifier = Modifier.fillMaxWidth()) { Text("End private call") }
        Button(onClick = {}, modifier = Modifier.fillMaxWidth().pointerInput(Unit) {
            awaitPointerEventScope {
                while (true) {
                    val ev = awaitPointerEvent()
                    val down = ev.changes.any { it.pressed }
                    FriendCircleRtc.setMuted(!down)
                }
            }
        }) { Text("Hold to talk (Walkie-Talkie)") }
        OutlinedTextField(room, { room = it }, label = { Text("Group channel ID") }, modifier = Modifier.fillMaxWidth())
        Button(enabled = FriendCircleSignal.connected && room.isNotBlank(), onClick = {
            try { FriendCircleRtc.joinGroup(ctx, room.trim()) } catch (e: Exception) { FriendCircleSignal.events.add("Group join failed: ${e.message}") }
        }, modifier = Modifier.fillMaxWidth()) { Text("Join group voice channel") }
        OutlinedButton(onClick = { FriendCircleRtc.leaveGroup() }, modifier = Modifier.fillMaxWidth()) { Text("Leave group channel") }
        OutlinedButton(onClick = { FriendCircleRtc.hangup(); FriendCircleRtc.leaveGroup(); FriendCircleSignal.close(); connected = false }, modifier = Modifier.fillMaxWidth()) { Text("Disconnect") }
        Text("Activity / signaling events", style = MaterialTheme.typography.titleMedium)
        LazyColumn(Modifier.weight(1f)) { items(events.toList()) { Text(it, style = MaterialTheme.typography.bodySmall) } }
        Text("Requires a configured signaling server. This client does not create accounts or host a server by itself.", style = MaterialTheme.typography.bodySmall)
    }
}
