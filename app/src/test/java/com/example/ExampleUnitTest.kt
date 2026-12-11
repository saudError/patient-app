package com.example

import com.example.data.model.Booking
import com.example.data.model.BookingStatus
import com.example.data.model.ConsultationType
import com.example.location.LocationUtils
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ExampleUnitTest {
    @Test
    fun haversineDistance_calculatesAccurateKm() {
        // Bengaluru (MG Road 12.9756, 77.6066) to Indiranagar (12.9784, 77.6408) ~ 3.7 km
        val km = LocationUtils.distanceKm(12.9756, 77.6066, 12.9784, 77.6408)
        assertTrue("Expected distance ~3.7 km, got $km", km in 3.0..4.5)
    }

    @Test
    fun bookingVideoCall_strictlyRequiresAcceptedOnline() {
        val pendingOnline = Booking(
            id = "b1",
            consultationType = ConsultationType.ONLINE.name,
            status = BookingStatus.PENDING.name
        )
        assertFalse(pendingOnline.canJoinVideoCall)

        val acceptedPhysical = Booking(
            id = "b2",
            consultationType = ConsultationType.PHYSICAL.name,
            status = BookingStatus.ACCEPTED.name
        )
        assertFalse(acceptedPhysical.canJoinVideoCall)

        val acceptedOnline = Booking(
            id = "b3",
            consultationType = ConsultationType.ONLINE.name,
            status = BookingStatus.ACCEPTED.name
        )
        assertTrue(acceptedOnline.canJoinVideoCall)
    }

    @Test
    fun safeEnumFallback_handlesUnknownServerValues() {
        assertEquals(BookingStatus.PENDING, BookingStatus.fromRaw("UNKNOWN_FUTURE_STATUS"))
        assertEquals(ConsultationType.PHYSICAL, ConsultationType.fromRaw("SOMETHING_ELSE"))
    }

    @Test
    fun agoraTokenInspector_sanitizesPrefixAndParsesSynthetic007Payload() {
        val cleaned = com.example.data.local.AgoraTokenInspector.sanitizeToken("RTC + RTM temp token007abc123 \n")
        assertEquals("007abc123", cleaned)

        // Build a minimal synthetic AccessToken2 payload (AppId + ServiceRtc)
        val appId = "0123456789abcdef0123456789abcdef"
        val channel = "hc_room_test"
        val uidStr = "2002"
        val buf = java.nio.ByteBuffer.allocate(256).order(java.nio.ByteOrder.LITTLE_ENDIAN)
        buf.putShort(4) // sig len
        buf.put(byteArrayOf(1, 2, 3, 4))
        buf.putShort(appId.length.toShort())
        buf.put(appId.toByteArray(Charsets.UTF_8))
        buf.putInt(1_700_000_000) // issueTs
        buf.putInt(86_400) // expire delta
        buf.putInt(42) // salt
        buf.putShort(1) // service count = 1 (ServiceRtc)
        buf.putShort(1) // serviceType = ServiceRtc
        buf.putShort(1) // privCount
        buf.putShort(1) // privilege key
        buf.putInt(1_700_086_400)
        buf.putShort(channel.length.toShort())
        buf.put(channel.toByteArray(Charsets.UTF_8))
        buf.putShort(uidStr.length.toShort())
        buf.put(uidStr.toByteArray(Charsets.UTF_8))

        val payload = ByteArray(buf.position())
        buf.flip()
        buf.get(payload)

        val deflater = java.util.zip.Deflater()
        deflater.setInput(payload)
        deflater.finish()
        val compOut = java.io.ByteArrayOutputStream()
        val tmp = ByteArray(256)
        while (!deflater.finished()) {
            val n = deflater.deflate(tmp)
            compOut.write(tmp, 0, n)
        }
        deflater.end()

        val syntheticToken = "007" + java.util.Base64.getEncoder().encodeToString(compOut.toByteArray())
        val parsed = com.example.data.local.AgoraTokenInspector.parseToken007(
            rawToken = "RTC + RTM temp token$syntheticToken",
            nowEpochSeconds = 1_700_000_100L
        )
        assertEquals(appId, parsed?.appId)
        assertEquals(channel, parsed?.channelName)
        assertEquals(2002, parsed?.rtcUid)
        assertFalse(parsed?.isExpired ?: true)
    }

    @Test
    fun partnerDoctorMapper_handlesArrayListShortTagsAndNumericTimestamps() {
        val partnerPayload = mapOf<String, Any?>(
            "userId" to "partner_doc_1",
            "name" to "Dr. Khan",
            "clinicName" to "Khan Homeo Clinic",
            "clinicAddress" to "MG Road, Mumbai",
            "clinicLatitude" to 19.076,
            "clinicLongitude" to 72.8777,
            "shortTags" to arrayListOf("Skin", "Allergy", "Immunity"),
            "specializations" to arrayListOf("Skin & Eczema", "Allergies"),
            "fee" to 650.0,
            "verified" to false,
            "rating" to 0.0,
            "reviewCount" to 0L,
            "createdAt" to 1700000000000L
        )
        val mapped = com.example.data.repository.DoctorRepository.mapDoctorProfile("partner_doc_1", partnerPayload)
        assertTrue("Expected Partner doctor to map cleanly", mapped != null)
        assertEquals("Dr. Khan", mapped?.name)
        assertEquals("Skin · Allergy · Immunity", mapped?.shortTags)
        assertEquals(650, mapped?.feePhysical)
        assertEquals(650, mapped?.feeOnline)
        assertTrue(mapped?.availableSlots?.isNotEmpty() == true)
    }
}
