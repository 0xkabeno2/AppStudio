package com.cue.pocketappbuilder.core

import com.cue.pocketappbuilder.core.cloud.CloudTemplateCatalog
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CloudTemplateCatalogTest {
    @Test
    fun `catalog ids are unique and workflows reference upstream and task`() {
        val all = CloudTemplateCatalog.all
        assertEquals(all.size, all.map { it.id }.toSet().size)
        assertTrue(all.size >= 10)
        for (t in all) {
            val y = CloudTemplateCatalog.workflowYaml(t)
            assertTrue(y.contains("github.com/${t.upstream}.git"))
            assertTrue(y.contains(t.gradleTask))
            assertTrue(y.contains("java-version: '${t.jdk}'"))
            assertTrue(y.startsWith("name: Pocket Build"))
        }
    }
}
