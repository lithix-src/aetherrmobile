package aetherrf.core

import kotlinx.serialization.Serializable
import java.net.URI
import java.net.URLDecoder
import java.security.SecureRandom

/**
 * The station and the login in a code. It is mostly an owner's login, or with [once] a code that works one time, so it stays in memory.
 * [certificate] is the SHA-256 of the station's own certificate, if nobody else vouches for it.
 */
class JoinLink(val station: String, val secret: String, val certificate: String? = null, val once: Boolean = false) {
    val host: String get() = station.substringAfter("://")

    /** A one-time code that makes an owner. It is for a browser, and the app never becomes one. */
    val ownersOnce: Boolean get() = !once && secret.startsWith("rfc_once_")
    override fun toString() = "JoinLink"
    override fun equals(other: Any?) = other is JoinLink && other.station == station && other.secret == secret && other.certificate == certificate && other.once == once
    override fun hashCode() = station.hashCode()

    companion object {
        private const val DEVICE = "device="
        private const val SIGN_IN = "sign-in="
        private const val CERTIFICATE = "cert="

        /** Whether a text has a login in it that should not stay in the clipboard. */
        fun hasLogin(text: String) = DEVICE in text || SIGN_IN in text

        /** Reads the link that the station prints, or returns null. Only an encrypted address is taken. */
        fun parse(text: String): JoinLink? = runCatching {
            val uri = URI(text.trim())
            if (uri.scheme != "https" || uri.host.isNullOrEmpty() || uri.userInfo != null) return null
            val parts = uri.rawFragment?.split("&") ?: return null
            fun part(name: String) = parts.firstOrNull { it.startsWith(name) }?.removePrefix(name)?.let { URLDecoder.decode(it, "UTF-8") }
            val code = part(DEVICE)
            val secret = code ?: part(SIGN_IN) ?: return null
            if (secret.isEmpty() || secret.any { it !in ' '..'~' }) return null
            // A fingerprint that cannot be read is no reason to go on without one.
            val certificate = part(CERTIFICATE)?.lowercase()
            if (certificate != null && !FINGERPRINT.matches(certificate)) return null
            JoinLink("https://${uri.host}${if (uri.port == -1) "" else ":${uri.port}"}", secret, certificate, once = code != null)
        }.getOrNull()

        private val FINGERPRINT = Regex("[0-9a-f]{64}")
    }
}

/** The login of this phone, with what it may do. It is stored encrypted. What was stored before 0.5 does not say more than the least. */
@Serializable
class Login(val station: String, val secret: String, val name: String, val scopes: Set<String> = Joiner.SCOPES, val certificate: String? = null) {
    override fun toString() = "Login"
}

/**
 * A joining with a one-time code. The secret is made here, and has to be stored before the first try: if the answer gets lost,
 * only the same secret works again. [givenUp] says that the person did not want to go on.
 */
@Serializable
class Joining(val station: String, val code: String, val certificate: String?, val secret: String, val givenUp: Boolean = false) {
    constructor(link: JoinLink) : this(link.station, link.secret, link.certificate, "rfc_" + Joiner.randomHex(20))
    val link: JoinLink get() = JoinLink(station, code, certificate, once = true)
    fun givenUp(now: Boolean) = Joining(station, code, certificate, secret, now)
    override fun toString() = "Joining"
}

/** over says that this code can never work any more. */
enum class JoinProblem(val words: String, val over: Boolean = false) {
    CODE_ENDED("The station does not know this code any more. Run task phone:link again, and scan the new one.", over = true),
    CODE_USED("Somebody used this code before this phone. If that was not you, revoke this login at the station now, under Settings, Access & agents. Then make a new code.", over = true),
    CODE_EXPIRED("This code is over. It works for 15 minutes. Make a new one at the station.", over = true),
    CODE_UNKNOWN("The station does not know this code. Make a new one at the station.", over = true),
    NO_ANSWER("The station does not answer. Is Tailscale on, on this phone and on the station’s computer?"),
    NO_ANSWER_NEAR("The station does not answer. This code is for its own port, so this phone has to be in the same network, such as your Wi-Fi."),
    BAD_CERTIFICATE("Something answered at this address, and could not prove to be your station. Nothing was sent to it."),
    WRONG_LOGIN("This code belongs to another kind of login. Scan the one that the station makes for a device.", over = true),
    STATION_TOO_OLD("This station cannot take reports from a phone yet. Update it first."),
    REFUSED("The station refused. Try again."),
}

/** Why there was no answer, in the words that fit this code. */
fun JoinLink.problem(e: NoAnswer) = when {
    e.badCertificate -> JoinProblem.BAD_CERTIFICATE
    certificate != null -> JoinProblem.NO_ANSWER_NEAR
    else -> JoinProblem.NO_ANSWER
}

sealed interface Joined {
    /** ownerEnded is false if the owner's login is still valid. It is called ownerName at the station. */
    data class Done(val login: Login, val ownerEnded: Boolean, val ownerName: String?) : Joined
    data class Failed(val problem: JoinProblem) : Joined
}

/** Makes a client for a station. The certificate is only for one that nobody else vouches for. */
typealias Connect = (station: String, secret: String?, certificate: String?) -> StationClient

/** Gives this phone a login of its own: from a one-time code, or from the owner's login in an older code, which it then ends. */
class Joiner(private val connect: Connect) {
    private fun connect(link: JoinLink, secret: String = link.secret) = connect(link.station, secret, link.certificate)

    /** Swaps a one-time code for the secret that this phone made. The same can be asked again if no answer came. */
    suspend fun use(half: Joining, keep: suspend (Login) -> Unit): Joined = try {
        val link = half.link
        val made = connect(link).useCode(half.secret)
        if (made.kind == "standalone" && made.scopes.none { it in TOO_MUCH }) {
            val login = Login(link.station, half.secret, made.name, made.scopes.toSet(), link.certificate)
            keep(login)
            Joined.Done(login, ownerEnded = true, ownerName = null)
        } else {
            // It is of no use here, and nobody should find a login on a phone that manages the station.
            try { connect(link, half.secret).endOwnLogin() } catch (_: Refused) { } catch (_: NoAnswer) { }
            Joined.Failed(JoinProblem.WRONG_LOGIN)
        }
    } catch (e: NoAnswer) {
        Joined.Failed(half.link.problem(e))
    } catch (e: Refused) {
        Joined.Failed(when {
            e.code == "code_used" -> JoinProblem.CODE_USED
            e.code == "code_expired" -> JoinProblem.CODE_EXPIRED
            e.status == 401 -> JoinProblem.CODE_UNKNOWN
            e.status == 404 -> JoinProblem.STATION_TOO_OLD
            else -> JoinProblem.REFUSED
        })
    }

    /** keep stores the new login. It is called before the owner's login ends, so that a phone is never left without any. */
    suspend fun join(link: JoinLink, keep: suspend (Login) -> Unit): Joined = try {
        val first = connect(link)
        val me = first.me()
        when {
            me.kind == "owner" -> asOwner(link, first, me, keep)
            // A code that is only for the app may bring fewer rights. The app then offers less.
            me.kind == "standalone" && me.scopes.containsAll(SCOPES) && WANTED.containsAll(me.scopes) ->
                Joined.Done(Login(link.station, link.secret, me.name, me.scopes.toSet(), link.certificate).also { keep(it) }, ownerEnded = true, ownerName = null)
            else -> Joined.Failed(JoinProblem.WRONG_LOGIN)
        }
    } catch (e: NoAnswer) {
        Joined.Failed(link.problem(e))
    } catch (e: Refused) {
        Joined.Failed(if (e.status == 401) JoinProblem.CODE_ENDED else JoinProblem.REFUSED)
    }

    private suspend fun asOwner(link: JoinLink, owner: StationClient, me: Me, keep: suspend (Login) -> Unit): Joined {
        val name = "phone-app-" + randomHex(4)
        val secret = try {
            owner.enroll(name, WANTED, listOf(FINDER) + owner.recipesToPlay())
        } catch (e: Refused) {
            return Joined.Failed(if (e.status == 400) JoinProblem.STATION_TOO_OLD else JoinProblem.REFUSED)
        } catch (e: NoAnswer) {
            forget(owner, name)
            throw e
        }
        val login = Login(link.station, secret, name, WANTED, link.certificate)
        try {
            if (connect(link, secret).me().scopes.toSet() != WANTED) throw Refused(200, "other_scopes", "")
        } catch (e: Exception) {
            forget(owner, name)
            throw e
        }
        keep(login)
        return Joined.Done(login, endOwner(link), me.name)
    }

    /** Ends the owner's login of the code. 401 says that an earlier try had worked. */
    suspend fun endOwner(link: JoinLink): Boolean {
        val owner = connect(link)
        repeat(TRIES) {
            try {
                owner.revoke(owner.me().client_id)
                return true
            } catch (e: Refused) {
                if (e.status == 401) return true
            } catch (_: NoAnswer) {
            }
        }
        return false
    }

    /** Removes a login that may have been made although no answer came. */
    private suspend fun forget(owner: StationClient, name: String) {
        try {
            owner.clients().filter { it.name == name && it.state == "active" }.forEach { owner.revoke(it.id) }
        } catch (_: Refused) {
        } catch (_: NoAnswer) {
        }
    }

    companion object {
        /** What the app cannot do without: reading, places, and reports. */
        val SCOPES = setOf("observe", "locate", "report")
        /** With refreshing, listening, watching and asking. Never “manage”: the phone changes no setting, schedule or login. */
        val WANTED = SCOPES + setOf("submit", "cancel", "live", "discuss")
        /** What no login of a phone has. One that the station adds later, and that the app does not know, is no reason to refuse. */
        private val TOO_MUCH = setOf("manage", "audit", "override_rf_params")
        /** Stands for all recipes that the station brings along. */
        const val FINDER = "finder"
        private const val TRIES = 3
        fun randomHex(bytes: Int) = ByteArray(bytes).also { SecureRandom().nextBytes(it) }.joinToString("") { "%02x".format(it) }
    }
}
