package com.camidefteri.app

import com.camidefteri.app.social.GroupsRepository
import com.camidefteri.app.social.SocialRepository
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GroupsTest {
    @Test
    fun randomGroupCodesAreSevenCharsStartingWithG() {
        repeat(200) {
            val code = GroupsRepository.randomCode()
            assertEquals(GroupsRepository.CODE_LENGTH, code.length)
            assertTrue(code, code.matches(Regex("^G[A-Z2-9]{6}$")))
            assertEquals(code, SocialRepository.normalizeCode(code))
            assertTrue(GroupsRepository.isGroupCode(code))
        }
    }

    @Test
    fun friendCodesAreNeverGroupCodes() {
        repeat(200) { assertFalse(GroupsRepository.isGroupCode(SocialRepository.randomCode())) }
        // A friend code may start with G, but it is only 6 long.
        assertFalse(GroupsRepository.isGroupCode("GABCDE"))
    }

    @Test
    fun typedCodesAreRoutedAfterCleaning() {
        assertTrue(GroupsRepository.isGroupCode(SocialRepository.normalizeCode("g-abc def")))
        assertTrue(GroupsRepository.isGroupCode(SocialRepository.normalizeCode(" GAB CDE2 ")))
        assertFalse(GroupsRepository.isGroupCode(SocialRepository.normalizeCode("ABC DEF")))
        assertFalse(GroupsRepository.isGroupCode(SocialRepository.normalizeCode("ABCDEFG")))
    }
}
