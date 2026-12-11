package com.example.firebase

import com.example.base.FirestoreEmulatorTestBase
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.UUID

class FirebaseAccountRepositoryRuleTest : FirestoreEmulatorTestBase() {

    private fun uniqueEmail(prefix: String): String =
        "${prefix}_${UUID.randomUUID().toString().replace("-", "").take(10)}@test.com"

    @Test
    fun createAndUpdateAndReadOwnProfile_succeeds() = runBlocking {
        val aliceEmail = uniqueEmail("alice")
        val uid = signInTestUser(aliceEmail)
        val repository = FirebaseAccountRepository(firestore, auth)

        val initial = UserAccountProfile(
            userId = uid,
            displayName = "Alice",
            email = aliceEmail,
            preferredLanguage = "en",
            expiryWarningDays = 14
        )

        val createResult = withTimeout(DEFAULT_TIMEOUT_MS) { repository.createUserProfile(initial) }
        assertTrue(createResult.isSuccess)

        val loaded = withTimeout(DEFAULT_TIMEOUT_MS) { repository.getUserProfile(uid) }
        assertTrue(loaded.isSuccess)
        assertEquals("Alice", loaded.getOrThrow()?.displayName)
        assertEquals("en", loaded.getOrThrow()?.preferredLanguage)

        val updated = initial.copy(
            displayName = "Alice Updated",
            preferredLanguage = "ar",
            expiryWarningDays = 30
        )
        val updateResult = withTimeout(DEFAULT_TIMEOUT_MS) { repository.updateUserProfile(updated) }
        assertTrue(updateResult.isSuccess)

        val reloaded = withTimeout(DEFAULT_TIMEOUT_MS) { repository.getUserProfile(uid).getOrThrow() }
        assertEquals("Alice Updated", reloaded?.displayName)
        assertEquals("ar", reloaded?.preferredLanguage)
        assertEquals(30, reloaded?.expiryWarningDays)
    }

    @Test
    fun saveObserveUpdateAndDeleteMedicine_ownerSucceeds() = runBlocking {
        val uid = signInTestUser(uniqueEmail("alice"))
        val repository = FirebaseAccountRepository(firestore, auth)
        val medId = "med_${UUID.randomUUID().toString().replace("-", "")}"

        val record = CloudMedicineRecord(
            medicineId = medId,
            userId = uid,
            tradeName = "Panadol Extra",
            scientificName = "Paracetamol",
            form = "tablets",
            strength = "500 mg",
            manufacturer = "GSK",
            expiryDateMillis = 1850000000000L,
            needsRefrigeration = false
        )

        val saveResult = withTimeout(DEFAULT_TIMEOUT_MS) { repository.saveMedicineRecord(record) }
        assertTrue(saveResult.isSuccess)
        assertEquals(medId, saveResult.getOrThrow())

        val observed = withTimeout(FLOW_TIMEOUT_MS) {
            repository.observeMedicineRecords(uid).first { list -> list.any { it.medicineId == medId } }
        }
        assertTrue(observed.any { it.tradeName == "Panadol Extra" })

        val updateResult = withTimeout(DEFAULT_TIMEOUT_MS) {
            repository.updateMedicineRecord(record.copy(tradeName = "Panadol Advance", needsRefrigeration = true))
        }
        assertTrue(updateResult.isSuccess)

        val fetched = withTimeout(DEFAULT_TIMEOUT_MS) {
            repository.getMedicineRecord(uid, medId).getOrThrow()
        }
        assertEquals("Panadol Advance", fetched?.tradeName)
        assertEquals(true, fetched?.needsRefrigeration)

        val deleteResult = withTimeout(DEFAULT_TIMEOUT_MS) {
            repository.deleteMedicineRecord(uid, medId)
        }
        assertTrue(deleteResult.isSuccess)
    }

    @Test
    fun crossUserAccess_failsWithPermissionDenied() = runBlocking {
        val aliceUid = signInTestUser(uniqueEmail("alice"))
        val aliceRepo = FirebaseAccountRepository(firestore, auth)
        val medId = "med_${UUID.randomUUID().toString().replace("-", "")}"

        withTimeout(DEFAULT_TIMEOUT_MS) {
            aliceRepo.upsertUserProfile(
                UserAccountProfile(userId = aliceUid, displayName = "Alice")
            ).getOrThrow()
            aliceRepo.saveMedicineRecord(
                CloudMedicineRecord(
                    medicineId = medId,
                    userId = aliceUid,
                    tradeName = "Brufen",
                    form = "tablets"
                )
            ).getOrThrow()
        }

        signInTestUser(uniqueEmail("bob"))
        val bobRepo = FirebaseAccountRepository(firestore, auth)

        val readProfileError = withTimeout(DEFAULT_TIMEOUT_MS) {
            bobRepo.getUserProfile(aliceUid).exceptionOrNull()
        }
        val profileFsEx = readProfileError?.unwrapFirestoreException()
        assertNotNull("Expected Firestore exception reading Alice profile", profileFsEx)
        assertEquals(FirebaseFirestoreException.Code.PERMISSION_DENIED, profileFsEx?.code)

        val readMedError = withTimeout(DEFAULT_TIMEOUT_MS) {
            bobRepo.getMedicineRecord(aliceUid, medId).exceptionOrNull()
        }
        val medFsEx = readMedError?.unwrapFirestoreException()
        assertNotNull("Expected Firestore exception reading Alice medicine", medFsEx)
        assertEquals(FirebaseFirestoreException.Code.PERMISSION_DENIED, medFsEx?.code)

        var observeError: Exception? = null
        try {
            withTimeout(FLOW_TIMEOUT_MS) {
                bobRepo.observeMedicineRecords(aliceUid).first()
            }
        } catch (e: Exception) {
            observeError = e
        }
        val observeFsEx = observeError?.unwrapFirestoreException()
        assertNotNull("Expected nested FirebaseFirestoreException, got $observeError", observeFsEx)
        assertEquals(FirebaseFirestoreException.Code.PERMISSION_DENIED, observeFsEx?.code)
    }

    @Test
    fun unauthenticatedAccess_failsWithPermissionDenied() = runBlocking {
        auth.signOut()
        val repository = FirebaseAccountRepository(firestore, auth)

        val profileError = withTimeout(DEFAULT_TIMEOUT_MS) {
            repository.getUserProfile("some_user_1").exceptionOrNull()
        }
        val profileFsEx = profileError?.unwrapFirestoreException()
        assertNotNull("Expected PERMISSION_DENIED for unauthenticated getUserProfile", profileFsEx)
        assertEquals(FirebaseFirestoreException.Code.PERMISSION_DENIED, profileFsEx?.code)

        var observeError: Exception? = null
        try {
            withTimeout(FLOW_TIMEOUT_MS) {
                repository.observeMedicineRecords("some_user_1").first()
            }
        } catch (e: Exception) {
            observeError = e
        }
        val observeFsEx = observeError?.unwrapFirestoreException()
        assertNotNull("Expected nested FirebaseFirestoreException, got $observeError", observeFsEx)
        assertEquals(FirebaseFirestoreException.Code.PERMISSION_DENIED, observeFsEx?.code)
    }

    private companion object {
        const val DEFAULT_TIMEOUT_MS = 5000L
        const val FLOW_TIMEOUT_MS = 3000L
    }
}
