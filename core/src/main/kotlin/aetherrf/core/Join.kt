package aetherrf.core

import kotlinx.serialization.Serializable
import java.net.URI
import java.net.URLDecoder
import java.security.SecureRandom

/** The station and the login in a code. The login is mostly an owner's, so it is kept only in memory. */
class JoinLink(val station: String, val secret: String) {
    val host: String get() = station.substringAfter("://")
    override fun toString() = "JoinLink"
    override fun equals(other: Any?) = other is JoinLink && other.station == station && other.secret == secret
    override fun hashCode() = station.hashCode()

    companion object {
        private const val MARK = "sign-in="

        /** Reads the link that `task phone:link` prints, or returns null. Only an encrypted address is taken. */
        fun parse(text: String): JoinLink? = runCatching {
            val uri = URI(text.trim())
            if (uri.scheme != "https" || uri.host.isNullOrEmpty() || uri.userInfo != null) return null
            val raw = uri.rawFragment?.split("&")?.firstOrNull { it.startsWith(MARK) }?.removePrefix(MARK) ?: return null
            val secret = URLDecoder.decode(raw, "UTF-8")
            if (secret.isEmpty() || secret.any { it !in ' '..'~' }) return null
            JoinLink("https://${uri.host}${if (uri.port == -1) "" else ":${uri.port}"}", secret)
        }.getOrNull()
    }
}

/** The login of this phone. It is stored encrypted. */
@Serializable
class Login(val station: String, val secret: String, val name: String) {
    override fun toString() = "Login"
}

enum class JoinProblem(val words: String) {
    CODE_ENDED("The station does not know this code any more. Run task phone:link again, and scan the new one."),
    NO_ANSWER("The station does not answer. Is Tailscale on, on this phone and on the station’s computer?"),
    BAD_CERTIFICATE("Something answered at this address, and could not prove to be your station. Nothing was sent to it."),
    WRONG_LOGIN("This code belongs to another kind of login. Scan the one from task phone:link."),
    STATION_TOO_OLD("This station cannot take reports from a phone yet. Update it first."),
    REFUSED("The station refused. Try again."),
}

sealed interface Joined {
    /** ownerEnded is false if the owner's login is still valid. It is called ownerName at the station. */
    data class Done(val login: Login, val ownerEnded: Boolean, val ownerName: String?) : Joined
    data class Failed(val problem: JoinProblem) : Joined
}

/** Turns the owner's login from a code into a small one for this phone, and ends the owner's. */
class Joiner(private val connect: (station: String, secret: String) -> StationClient) {
    /** keep stores the new login. It is called before the owner's login ends, so that a phone is never left without any. */
    suspend fun join(link: JoinLink, keep: suspend (Login) -> Unit): Joined = try {
        val first = connect(link.station, link.secret)
        val me = first.me()
        when {
            me.kind == "owner" -> asOwner(link, first, me, keep)
            // A code that is only for the app may bring fewer rights. The app then offers less.
            me.kind == "standalone" && me.scopes.containsAll(SCOPES) && WANTED.containsAll(me.scopes) ->
                Joined.Done(Login(link.station, link.secret, me.name).also { keep(it) }, ownerEnded = true, ownerName = null)
            else -> Joined.Failed(JoinProblem.WRONG_LOGIN)
        }
    } catch (e: NoAnswer) {
        Joined.Failed(if (e.badCertificate) JoinProblem.BAD_CERTIFICATE else JoinProblem.NO_ANSWER)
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
        val login = Login(link.station, secret, name)
        try {
            if (connect(link.station, secret).me().scopes.toSet() != WANTED) throw Refused(200, "other_scopes", "")
        } catch (e: Exception) {
            forget(owner, name)
            throw e
        }
        keep(login)
        return Joined.Done(login, endOwner(link), me.name)
    }

    /** Ends the owner's login of the code. 401 says that an earlier try had worked. */
    suspend fun endOwner(link: JoinLink): Boolean {
        val owner = connect(link.station, link.secret)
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
        /** Stands for all recipes that the station brings along. */
        const val FINDER = "finder"
        private const val TRIES = 3
        fun randomHex(bytes: Int) = ByteArray(bytes).also { SecureRandom().nextBytes(it) }.joinToString("") { "%02x".format(it) }
    }
}
