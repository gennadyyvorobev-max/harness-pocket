package com.labteto.dshmobile.ui.pocket

import android.content.Context
import androidx.compose.runtime.staticCompositionLocalOf
import com.labteto.dshmobile.core.pocket.FeatureJournal
import com.labteto.dshmobile.core.pocket.FeaturePreview
import com.labteto.dshmobile.core.pocket.PocketFeatures
import com.labteto.dshmobile.core.pocket.PocketJournal
import com.labteto.dshmobile.core.pocket.PocketLayout
import com.labteto.dshmobile.core.pocket.PocketLayouts
import com.labteto.dshmobile.core.pocket.PocketPreview
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

internal val LocalPocketLayout = staticCompositionLocalOf { PocketLayout() }

internal class PocketLayoutStore(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("pocket_layout", Context.MODE_PRIVATE)
    private val lock = Mutex()
    private val mutable = MutableStateFlow(PocketJournal())
    val state = mutable.asStateFlow()
    private val featureMutable = MutableStateFlow(FeatureJournal())
    val features = featureMutable.asStateFlow()

    suspend fun load() = lock.withLock {
        mutable.value = withContext(Dispatchers.IO) {
            PocketLayouts.restore(runCatching { prefs.getString("journal", null) }.getOrNull())
        }
        featureMutable.value = withContext(Dispatchers.IO) {
            PocketFeatures.restore(runCatching { prefs.getString("features", null) }.getOrNull())
        }
    }

    suspend fun installFeature(preview: FeaturePreview) = updateFeatures { PocketFeatures.replace(it, preview) }
    suspend fun removeFeature(id: String, revision: Long) = updateFeatures { PocketFeatures.remove(it, id, revision) }
    suspend fun undoFeature() = updateFeatures(PocketFeatures::undo)

    private suspend fun updateFeatures(transform: (FeatureJournal) -> FeatureJournal?): Boolean = lock.withLock {
        val next = transform(featureMutable.value) ?: return false
        withContext(Dispatchers.IO + kotlinx.coroutines.NonCancellable) {
            val persisted = runCatching {
                prefs.edit().putString("features", PocketFeatures.save(next)).commit()
            }.getOrDefault(false)
            if (persisted) featureMutable.value = next
            persisted
        }
    }

    suspend fun apply(proposal: PocketPreview) = update { PocketLayouts.apply(it, proposal) }
    suspend fun rollback() = update(PocketLayouts::rollback)
    suspend fun clear() = update(PocketLayouts::clear)

    private suspend fun update(transform: (PocketJournal) -> PocketJournal?): Boolean = lock.withLock {
        val next = transform(mutable.value) ?: return false
        // Single preference, committed before publishing. NonCancellable keeps memory and disk coherent
        // even if the viewer navigates away while the atomic disk write is completing.
        withContext(Dispatchers.IO + kotlinx.coroutines.NonCancellable) {
            val persisted = runCatching {
                prefs.edit().putString("journal", PocketLayouts.save(next)).commit()
            }.getOrDefault(false)
            if (persisted) mutable.value = next
            persisted
        }
    }
}

internal val LocalPocketStore = staticCompositionLocalOf<PocketLayoutStore?> { null }
