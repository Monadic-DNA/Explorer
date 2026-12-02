package com.monadicdna.explorer

import androidx.compose.ui.test.junit4.createAndroidComposeRule
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import java.io.File
import java.util.UUID

class StudyAnalysisTest {
    @get:Rule val activity=createAndroidComposeRule<MainActivity>()

    @Test fun singleStudyNoticeUsesCurrentMatchNotAnUnrelatedSavedRow() {
        lateinit var model:ExplorerModel
        activity.runOnUiThread {
            model=ExplorerModel(activity.activity.application,SecureDataVault(activity.activity,TestVaultProtector(),File(activity.activity.cacheDir,"study-${UUID.randomUUID()}")),TestSyncKeys())
            model.authenticate={}
            model.run("Preparing test vault") {
                model.unlockData()
                model.metadata=Core.storeImportGenotype(model.storeHandle!!,"# 23andMe\nrs1 1 100 AG\n".toByteArray(),"test.txt")
            }
        }
        activity.waitUntil(10_000){!model.busy}
        assertNull(model.error)
        fun study(accession:String, risk:String)=json("id" to 123,"study_accession" to accession,"disease_trait" to "Test trait","study" to "Test study","snps" to "rs1 rs2","strongest_snp_risk_allele" to risk,"or_or_beta" to "1.2","ci_text" to "[1.1-1.3]")
        val matching=study("GCST1","rs1-A")
        activity.runOnUiThread { model.analyze(matching) }
        activity.waitUntil(10_000){!model.busy}
        activity.runOnUiThread {
            assertNull(model.error)
            assertEquals("Match saved to Results.",model.notice)
            assertEquals("GCST1",model.resultFor(123)!!.getString("gwasId"))
            model.analyze(study("GCST2","rs2-G"))
        }
        activity.waitUntil(10_000){!model.busy}
        activity.runOnUiThread {
            assertNull(model.error)
            assertEquals("Your DNA has no called genotype for this study's risk variant.",model.notice)
            assertEquals("GCST1",model.resultFor(123)!!.getString("gwasId"))
            model.analyze(study("GCST1","rs2-G"))
        }
        activity.waitUntil(10_000){!model.busy}
        activity.runOnUiThread {
            assertNull(model.error)
            assertEquals("Your DNA has no called genotype for this study's risk variant.",model.notice)
            assertNull(model.resultFor(123))
            model.clear()
        }
        activity.waitUntil(10_000){!model.dataUnlocked && !model.locking}
    }
}