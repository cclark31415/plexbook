package com.chrisclark.plexbook

import androidx.room.EntityInsertAdapter
import androidx.room.EntityUpsertAdapter
import org.junit.Assert.assertTrue
import org.junit.Test

class BookUpsertPreservesProgressTest {

    @Test
    fun bookDaoImplUsesEntityUpsertAdapterInsteadOfInsertReplace() {
        val daoImpl = Class.forName("com.chrisclark.plexbook.data.local.BookDao_Impl")
        val fieldTypes = daoImpl.declaredFields.map { it.type }

        assertTrue(
            "BookDao_Impl must use EntityUpsertAdapter so syncing books updates in-place instead of triggering ON DELETE CASCADE on playback_positions",
            fieldTypes.any { EntityUpsertAdapter::class.java.isAssignableFrom(it) }
        )
        assertTrue(
            "BookDao_Impl must not use top-level EntityInsertAdapter (INSERT OR REPLACE)",
            fieldTypes.none { EntityInsertAdapter::class.java.isAssignableFrom(it) }
        )
    }
}
