package com.bekti.sift.data

import com.bekti.sift.source.SortBy
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

class AppDataSerializerTest {
    @Test
    fun readsAChoiceANewerVersionAddedAsTheDefault() = runTest {
        val saved = """{"settings":{"tileSize":200,"sort":{"by":"Color","descending":true}}}"""
        val settings = AppDataSerializer.readFrom(saved.byteInputStream()).settings
        assertEquals(200, settings.tileSize)
        assertEquals(SortBy.Name, settings.sort.by)
    }
}
