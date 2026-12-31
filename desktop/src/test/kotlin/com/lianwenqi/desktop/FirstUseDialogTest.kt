package com.lianwenqi.desktop

import com.lianwenqi.app.about.AboutItem
import com.lianwenqi.app.about.AboutPlatform
import com.lianwenqi.app.about.FirstUseConsent
import com.lianwenqi.app.about.firstUseSummary
import java.awt.Container
import java.awt.event.ActionEvent
import javax.swing.JButton
import javax.swing.JComponent
import javax.swing.JLabel
import javax.swing.JTextArea
import javax.swing.JTextPane
import javax.swing.SwingUtilities
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class FirstUseDialogTest {
    @get:Rule val temp = TemporaryFolder()

    private fun controls(root: Container): List<Container> = root.components.filterIsInstance<Container>()
        .flatMap { listOf(it) + controls(it) }

    private fun Container.click(text: String) = controls(this).filterIsInstance<JButton>().single { it.text == text }.doClick(0)

    private fun Container.escape() {
        val page = components.single() as JComponent
        page.actionMap.get("ESCAPE").actionPerformed(ActionEvent(page, ActionEvent.ACTION_PERFORMED, "ESCAPE"))
    }

    @Test fun readingBothDocumentsAndLeavingNeverRecordsAcceptance() {
        val store = FirstUseConsent(temp.root)
        SwingUtilities.invokeAndWait {
            setupUi()
            var choice: Boolean? = null
            val panel = firstUsePanel(store) { choice = it }
            val summary = controls(panel).filterIsInstance<JTextPane>().single()
            assertFalse(summary.isEditable)
            for (section in firstUseSummary(AboutPlatform.WINDOWS)) {
                assertTrue(section.heading in summary.text && section.body in summary.text)
            }
            for (item in listOf(AboutItem.PRIVACY, AboutItem.DISCLAIMER)) {
                panel.click("查看" + item.title)
                val document = controls(panel).filterIsInstance<JTextArea>().single()
                assertFalse(document.isEditable)
                assertTrue(item.sections(AboutPlatform.WINDOWS).all { it.heading in document.text && it.body in document.text })
                if (item == AboutItem.PRIVACY) panel.click("返回摘要") else panel.escape()
                assertTrue(summary in controls(panel))
                assertNull(choice)
            }
            panel.escape()
            assertEquals(false, choice)
        }
        assertFalse(store.isAccepted())
        assertFalse(confirmFirstUse(store) { false })
    }

    @Test fun onlyExplicitAgreementPersistsAndSkipsLaterPromptsForThisUser() {
        val settings = temp.newFolder("用户设置")
        val store = FirstUseConsent(settings)
        SwingUtilities.invokeAndWait {
            setupUi()
            var choice: Boolean? = null
            firstUsePanel(store) { choice = it }.click("不同意并退出")
            assertEquals(false, choice)
            assertFalse(store.isAccepted())
            firstUsePanel(store) { choice = it }.click("同意并继续")
            assertEquals(true, choice)
        }
        assertTrue(confirmFirstUse(FirstUseConsent(settings)) { error("不应重复弹出协议") })
        assertFalse(confirmFirstUse(FirstUseConsent(temp.newFolder("另一个用户"))) { false })
    }

    @Test fun failedWriteKeepsSummaryOpenAndAllowsExit() {
        val store = FirstUseConsent(temp.newFile("无法使用的目录"))
        SwingUtilities.invokeAndWait {
            setupUi()
            var choice: Boolean? = null
            val panel = firstUsePanel(store) { choice = it }
            panel.click("同意并继续")
            assertNull(choice)
            assertTrue(controls(panel).filterIsInstance<JLabel>().any { it.isVisible && it.text.startsWith("无法保存") })
            panel.click("不同意并退出")
            assertEquals(false, choice)
        }
        assertFalse(store.isAccepted())
    }
}
