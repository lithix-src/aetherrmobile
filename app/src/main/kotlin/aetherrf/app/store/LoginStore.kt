package aetherrf.app.store

import aetherrf.core.HowOften
import aetherrf.core.Joining
import aetherrf.core.Less
import aetherrf.core.Login
import aetherrf.core.Offers
import aetherrf.core.Sense
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.AtomicFile
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import java.io.IOException
import java.security.GeneralSecurityException
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** What the app remembers. It has no place and nothing that was measured. */
@Serializable
class Saved(val login: Login, val sourceId: String, val phoneName: String, val takesPart: Boolean, val asked: Boolean, val off: Set<Sense> = emptySet(),
    /** Whether it goes on while the app is out of sight, and how often it reports. */
    val background: Boolean = true, val often: HowOften = HowOften.USUAL,
    /** What the station may ask for, and what it asked this phone to do less. The latter counts also while there is no network. */
    val offers: Offers = Offers(), val less: Less = Less(),
    /** When the phone last sent its place with a low battery, in seconds. Never where it was. */
    val lastPlaceAt: Long? = null,
    /** When an exact place last left the phone, for whatever reason. Never where it was. */
    val exactAt: Long? = null,
    /** What the station calls the owner's login of the code, while that is still valid. Never the login itself. */
    val ownerStays: String? = null,
) {
    fun with(takesPart: Boolean = this.takesPart, asked: Boolean = this.asked, off: Set<Sense> = this.off, background: Boolean = this.background, often: HowOften = this.often,
        offers: Offers = this.offers, less: Less = this.less, lastPlaceAt: Long? = this.lastPlaceAt,
        exactAt: Long? = this.exactAt, ownerStays: String? = this.ownerStays) = Saved(login, sourceId, phoneName, takesPart, asked, off, background, often, offers, less, lastPlaceAt, exactAt, ownerStays)
    fun withoutOwner() = Saved(login, sourceId, phoneName, takesPart, asked, off, background, often, offers, less, lastPlaceAt, exactAt)
    override fun toString() = "Saved"
}

/** Encrypts and decrypts with a key that nobody can read. */
interface Locker {
    fun lock(plain: ByteArray): ByteArray
    fun open(locked: ByteArray): ByteArray
}

/** Keeps the login in an encrypted file, and one that is not finished in another, in the folder that Android leaves out of backups. */
class LoginStore(folder: File, private val locker: Locker) {
    private val file = AtomicFile(File(folder, "login"))
    private val joining = AtomicFile(File(folder, "joining"))

    /** Returns null if there is none, or if it cannot be opened any more. Then the phone joins again. */
    fun read(): Saved? = read(file)
    fun write(saved: Saved) = write(file, Json.encodeToString(saved))
    fun forget() = file.delete()

    /** A joining with a one-time code whose answer has not come yet. */
    fun joining(): Joining? = read(joining)
    fun write(half: Joining) = write(joining, Json.encodeToString(half))
    fun forgetJoining() = joining.delete()

    private inline fun <reified T> read(file: AtomicFile): T? = try {
        Json.decodeFromString<T>(locker.open(file.readFully()).decodeToString())
    } catch (_: IOException) {
        null
    } catch (_: GeneralSecurityException) {
        null
    } catch (_: IllegalArgumentException) {
        null
    }

    private fun write(file: AtomicFile, text: String) {
        val locked = locker.lock(text.encodeToByteArray())
        val out = file.startWrite()
        try {
            out.write(locked)
            file.finishWrite(out)
        } catch (e: IOException) {
            file.failWrite(out)
            throw e
        }
    }
}

/** The key is made in the Android Keystore, and cannot leave it. */
class KeystoreLocker : Locker {
    private fun key(): SecretKey {
        val store = KeyStore.getInstance(STORE).apply { load(null) }
        (store.getKey(ALIAS, null) as? SecretKey)?.let { return it }
        val spec = KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).setKeySize(256).build()
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, STORE).apply { init(spec) }.generateKey()
    }

    override fun lock(plain: ByteArray): ByteArray {
        val cipher = Cipher.getInstance(HOW).apply { init(Cipher.ENCRYPT_MODE, key()) }
        return cipher.iv + cipher.doFinal(plain)
    }

    override fun open(locked: ByteArray): ByteArray {
        if (locked.size <= IV) throw GeneralSecurityException("too short")
        val cipher = Cipher.getInstance(HOW).apply { init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, locked, 0, IV)) }
        return cipher.doFinal(locked, IV, locked.size - IV)
    }

    private companion object {
        const val STORE = "AndroidKeyStore"
        const val ALIAS = "aetherrf-login"
        const val HOW = "AES/GCM/NoPadding"
        const val IV = 12
    }
}
