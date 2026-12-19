package com.lianwenqi.sync

import java.io.Closeable
import java.net.*
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.concurrent.thread
import kotlinx.serialization.Serializable

interface DeviceSettings {
    fun get(key: String): String?
    fun set(key: String, value: String)
}
data class LinkState(
    val name: String, val scope: Scope = Scope(), val visible: Boolean = false,
    val searching: Boolean = false, val devices: List<LanPeer> = emptyList(),
    val peer: String = "", val connected: Boolean = false, val incoming: Boolean = false,
    val verify: String = "", val primaryPhone: Boolean? = null, val auto: Boolean = false,
    val working: Boolean = false, val status: String = "开启局域网可见后，搜索另一台设备"
)
@Serializable private data class Command(val primary: Boolean?, val auto: Boolean, val now: Boolean)

class ShelfLink(private val phone: Boolean, private val id: String, private val prefs: DeviceSettings,
                private val store: ShelfStore, private val notify: (LinkState) -> Unit) : Closeable {
    @Volatile var state = LinkState(prefs.get("name") ?: if (phone) "我的手机" else "我的电脑")
        private set
    private val keys by lazy {
        val saved = prefs.get("identity")
        DeviceKeys.load(saved).also { if (saved == null) prefs.set("identity",it.encode()) }
    }
    @Volatile private var listener: ServerSocket? = null
    private var ad: Closeable? = null
    @Volatile private var active: Socket? = null
    @Volatile private var decision: Boolean? = null
    private val requested = AtomicBoolean()
    @Synchronized private fun update(change: LinkState.() -> LinkState) {
        state = state.change()
        notify(state)
    }
    fun configure(name: String, scope: Scope) = update {
        if (visible) this else copy(name = name.take(24), scope = scope)
    }
    fun start(address: InetAddress? = null) = startListening(address,LanDiscovery::advertise)

    internal fun startListening(address: InetAddress?, advertise: (InetAddress,Int,String,Boolean) -> Closeable) {
        val s = state
        if (s.visible || active != null) return
        if (!LanDiscovery.validName(s.name.trim()) || s.scope.label().isEmpty()) {
            update { copy(status = "请填写设备名称并至少勾选一项") }
            return
        }
        val server = ServerSocket()
        listener = server
        update { copy(visible = true, name = name.trim(), status = "正在开启…") }
        thread(isDaemon = true) {
            try {
                val ip = address ?: NetworkInterface.getNetworkInterfaces().toList()
                    .filter { it.isUp && !it.isLoopback }.sortedBy { !it.name.startsWith("wlan") }
                    .flatMap { it.inetAddresses.toList() }.firstOrNull { LanAddress.allowed(it) && !it.isLoopbackAddress }
                    ?: error("未找到局域网，请检查 Wi-Fi")
                prefs.set("name",state.name)
                server.bind(InetSocketAddress(ip,0))
                synchronized(this) {
                    if (listener !== server) return@thread
                    ad = advertise(ip,server.localPort,state.name,phone)
                    update { copy(status = "等待连接 · ${ip.hostAddress}") }
                }
                search()
                while (!server.isClosed) {
                    val socket = server.accept()
                    if (!LanAddress.allowed(socket.inetAddress) || !begin(socket,true,null)) socket.close()
                }
            } catch (e: Exception) {
                if (listener === server) {
                    close()
                    update { copy(status = "开启失败 · ${e.message}") }
                }
            }
        }
    }
    fun search() {
        val server = listener ?: return
        if (state.searching || active != null || !server.isBound) return
        update { copy(searching = true, devices = emptyList()) }
        thread(isDaemon = true) {
            val result = runCatching {
                val ip = server.inetAddress
                val broadcast = NetworkInterface.getByInetAddress(ip)?.interfaceAddresses
                    ?.firstOrNull { it.address == ip }?.broadcast ?: InetAddress.getByName("255.255.255.255")
                LanDiscovery.search(broadcast).filter { it.phone != phone } }
            if (server === listener) update {
                copy(searching = false, devices = result.getOrDefault(emptyList()),
                    status = if (peer.isNotEmpty()) status else if (result.isFailure) "搜索失败，请检查网络"
                        else if (result.getOrNull().isNullOrEmpty()) "暂无设备，请确认双方已开启可见并连接同一网络" else "请选择设备")
            }
        }
    }
    fun connect(peer: LanPeer) {
        val socket = Socket()
        if (!begin(socket,false,peer)) socket.close()
    }
    @Synchronized private fun begin(socket: Socket, incoming: Boolean, target: LanPeer?): Boolean {
        if (active != null || listener == null) return false
        active = socket
        decision = null
        requested.set(false)
        val scope = state.scope
        update { copy(peer = target?.name ?: "新设备", incoming = incoming, status = "正在连接…") }
        thread(isDaemon = true) {
            var message = "连接已断开"
            try {
                socket.use {
                    if (target != null) socket.connect(LanAddress.endpoint(target.endpoint),6000)
                    socket.soTimeout = 10000
                    socket.tcpNoDelay = true
                    val wire = ShelfWire(socket, keys, state.name, phone, id, incoming)
                    require(target == null || target.name == wire.peer.name) { "设备名称变化，请刷新" }
                    socket.soTimeout = 120000
                    wire.put(scope)
                    val shared = scope.common(wire.get<Scope>())
                    require(shared.label().isNotEmpty()) { "双方没有共同勾选的内容" }
                    val trust = "trust.${prefs.get("trustEpoch").orEmpty()}.${wire.fingerprint}.${wire.peer.id}"
                    val remembered = prefs.get(trust) == wire.peer.name
                    wire.put(remembered)
                    val known = wire.get<Boolean>() && remembered
                    update { copy(peer = wire.peer.name, scope = shared, verify = if (known) "" else wire.checkWords,
                        status = "等待双方允许连接") }
                    if (!known) {
                        val end = System.nanoTime() + 90_000_000_000L
                        while (decision == null && !socket.isClosed && System.nanoTime() < end) Thread.sleep(150)
                        check(decision == true) { "连接未获允许" }
                    }
                    wire.send("allow")
                    check(wire.read() == "allow")
                    if (!known) prefs.set(trust,wire.peer.name)
                    update { copy(connected = true, verify = "", status = if (incoming) "等待对方选择主数据库" else "请选择主数据库") }
                    val transfer = ShelfTransfer(store,phone,wire)
                    var last = 0L
                    while (!socket.isClosed) {
                        val manual = requested.getAndSet(false)
                        val s = state
                        val mine = Command(s.primaryPhone,s.auto,manual ||
                            (s.auto && s.primaryPhone != null && (last == 0L || System.nanoTime()-last >= 30_000_000_000L)))
                        if (!incoming) wire.put(mine)
                        val cmd = if (incoming) wire.get<Command>() else mine
                        if (incoming) wire.put(manual)
                        val run = (if (incoming) manual else wire.get<Boolean>()) || cmd.now
                        val primary = if (incoming) cmd.primary else s.primaryPhone
                        if (incoming && (primary != s.primaryPhone || cmd.auto != s.auto))
                            update { copy(primaryPhone = primary, auto = cmd.auto, status = "已连接") }
                        if (run && primary != null) {
                            update { copy(working = true, status = "正在核对书库…") }
                            val result = transfer.run(shared,primary) { text -> update { copy(status = text) } }
                            last = System.nanoTime()
                            update { copy(working = false, status = result + " · " + java.text.SimpleDateFormat("HH:mm:ss",java.util.Locale.ROOT).format(java.util.Date())) }
                        }
                        if (!incoming) Thread.sleep(700)
                    }
                }
            } catch (e: Exception) {
                if (e !is java.io.IOException && e !is java.security.GeneralSecurityException)
                    message = "连接中断 · ${e.message?.take(100)}"
            } finally {
                synchronized(this) {
                    active = null
                    update { LinkState(name,scope,visible,status = message) }
                }
            }
        }
        return true
    }
    fun approve(allow: Boolean) {
        decision = allow
        update { copy(verify = "") }
    }
    fun mode(primaryPhone: Boolean?, auto: Boolean) = update {
        if (!connected || incoming || working) this else copy(primaryPhone = primaryPhone, auto = auto, status = "已连接")
    }
    fun sync() { if (state.connected && state.primaryPhone != null && !state.working) requested.set(true) }
    fun forgetDevices() {
        if (state.visible) return
        prefs.set("trustEpoch",newId())
        update { copy(status = "已清除授权，下次连接需要重新允许") }
    }
    fun disconnect() { active?.close() }
    @Synchronized override fun close() {
        val server = listener
        listener = null
        ad?.close()
        server?.close()
        disconnect()
        update { copy(visible = false, searching = false, devices = emptyList(), status = "已关闭局域网可见") }
    }
}
