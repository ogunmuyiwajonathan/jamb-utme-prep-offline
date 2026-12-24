package com.example.data.local

import android.content.Context
import android.util.Log
import com.example.data.model.JambTopicTaxonomy
import com.example.data.remote.AlocApiClient
import com.example.data.remote.AlocSyllabusPolicy
import kotlinx.coroutines.flow.first
import org.json.JSONObject

/**
 * Imports the bundled offline ALOC pack
 * from app/src/main/assets/alocpack/ into Room, exactly once per manifest.
 *
 * The asset files are raw ALOC responses, so they go through the same parser
 * as live downloads — identical filtering, text normalisation, id scheme and
 * diagram URLs.
 */
class BundledAlocImporter(
    private val context: Context,
    private val questionDao: QuestionDao,
    private val prefsRepo: UserPreferencesRepository,
    private val alocApi: AlocApiClient = AlocApiClient()
) {
    companion object {
        private const val TAG = "BundledAlocImporter"
        private const val ASSET_DIR = "alocpack"
        private const val MANIFEST = "$ASSET_DIR/manifest.json"

        /**
         * Bump whenever parser/policy filtering changes what should be imported.
         * v3 re-imports the bundled pack now that CRK, Government and Literature
         * are accepted by the parser (v2 kept the English 2013 'The Potter's Wheel'
         * questions that earlier cleanup had deleted).
         */
        private const val IMPORT_POLICY_VERSION = "policy-v3-8subjects"
    }

    suspend fun importIfNeeded(): Int {
        val manifestText = readAsset(MANIFEST) ?: run {
            Log.d(TAG, "No bundled ALOC manifest; using starter seed only.")
            return 0
        }
        val manifest = runCatching { JSONObject(manifestText) }.getOrElse {
            Log.w(TAG, "Malformed bundled manifest", it)
            return 0
        }
        val generatedAt = manifest.optString("generatedAt").ifBlank { "unknown" }
        val version =
            "alocpack:${manifest.optInt("totalCells", manifest.optJSONArray("cells")?.length() ?: 0)}-$generatedAt-$IMPORT_POLICY_VERSION"
        if (prefsRepo.bundledAlocImportVersion.first() == version) {
            Log.d(TAG, "Bundled ALOC pack already imported ($version).")
            return 0
        }

        val cells = manifest.optJSONArray("cells") ?: return 0
        var inserted = 0
        var failures = 0
        for (i in 0 until cells.length()) {
            val cell = cells.optJSONObject(i) ?: continue
            val relativePath = cell.optString("file").trim()
            if (relativePath.isEmpty()) continue
            val subject = cell.optString("subject").trim()
            val year = cell.optInt("year")
            if (subject.isEmpty() || year <= 0) continue

            val rawJson = readAsset("$ASSET_DIR/$relativePath")
            if (rawJson == null) {
                Log.w(TAG, "Missing asset $relativePath")
                failures++
                continue
            }
            val batch = runCatching {
                alocApi.parseAlocResponse(
                    rawJson = rawJson,
                    subjectSlug = subject,
                    requestedYear = year,
                    minYear = AlocSyllabusPolicy.BUNDLED_MIN_YEAR
                )
            }.getOrElse {
                Log.w(TAG, "Failed to parse $relativePath", it)
                failures++
                null
            } ?: continue

            if (batch.questions.isNotEmpty()) {
                // Tag offline so topic pages never need another ALOC/Gemini call.
                val tagged = batch.questions.map { q ->
                    if (q.topic.isBlank() || q.topic.startsWith("Past Question")) {
                        q.copy(
                            topic = JambTopicTaxonomy.classify(
                                q.subject,
                                "${q.questionHtml} ${q.baseExplanation}",
                                q.section
                            )
                        )
                    } else {
                        q
                    }
                }
                questionDao.upsertAll(tagged)
                inserted += tagged.size
                Log.d(TAG, "Imported $subject/$year: ${tagged.size} questions")
            }
        }

        // Mark as imported even when some cells were missing, so a partial pack
        // doesn't get re-imported on every launch. Deleting the app's DataStore
        // or bumping the manifest regenerates the import.
        prefsRepo.saveBundledAlocImportVersion(version)
        Log.i(TAG, "Bundled ALOC import finished: $inserted questions, $failures failed cells")
        return inserted
    }

    private fun readAsset(path: String): String? = try {
        context.assets.open(path).bufferedReader().use { it.readText() }
    } catch (_: Exception) {
        null
    }
}
