package aetherrf.core

import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import okhttp3.tls.HeldCertificate
import java.security.MessageDigest
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertTrue

/** The station's own port, with a certificate that nobody else vouches for. */
class CertificateTest {
    // Its name fits nothing, because only the fingerprint counts.
    private val own = HeldCertificate.Builder().commonName("AetherRF station").addSubjectAlternativeName("192.168.1.20").build()
    private val other = HeldCertificate.Builder().commonName("AetherRF station").addSubjectAlternativeName("127.0.0.1").build()
    private val station = SimulatedStation(certificate = own)
    private fun mark(one: HeldCertificate) = MessageDigest.getInstance("SHA-256").digest(one.certificate.encoded).joinToString("") { "%02x".format(it) }
    private val joiner = Joiner { base, secret, certificate -> StationClient(base, secret, timeoutMs = 2_000, certificate = certificate) }
    private fun use(certificate: String?) = runBlocking { joiner.use(Joining(JoinLink(station.url, station.invite("report", "observe"), certificate, once = true))) {} }
    @AfterTest fun close() = station.close()

    @Test fun `the certificate that the code names is the only one that is taken`() {
        val login = assertIs<Joined.Done>(use(mark(own))).login
        assertEquals(mark(own), login.certificate)
        assertTrue(runBlocking { StationClient(station.url, login.secret, certificate = login.certificate).me() }.scopes.isNotEmpty())
    }

    @Test fun `with any other certificate nothing is sent`() {
        for (named in listOf(mark(other), null)) assertEquals(JoinProblem.BAD_CERTIFICATE, assertIs<Joined.Failed>(use(named)).problem)
        assertTrue(station.requests.isEmpty())
    }

    @Test fun `an answer that goes on is held to the same certificate`() = runBlocking<Unit> {
        assertTrue(assertFailsWith<NoAnswer> { StationClient(station.url, "rfc_owner", certificate = mark(other)).lines("/v1/health").toList() }.badCertificate)
        assertTrue(StationClient(station.url, "rfc_owner", certificate = mark(own)).lines("/v1/health").toList().isNotEmpty())
        assertEquals(listOf("GET /v1/health"), station.requests)
    }

    @Test fun `one station's certificate opens no other`() = runBlocking<Unit> {
        SimulatedStation(certificate = other).use { second ->
            StationClient(station.url, null, certificate = mark(own)).health()
            assertTrue(assertFailsWith<NoAnswer> { StationClient(second.url, null, certificate = mark(own)).health() }.badCertificate)
        }
    }
}
