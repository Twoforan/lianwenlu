package com.lianwenqi.desktop

import com.lianwenqi.sync.BookDraft
import com.lianwenqi.sync.DraftChapter
import com.lianwenqi.sync.DraftOutline
import java.awt.Color
import java.awt.Dimension
import java.awt.image.BufferedImage
import javax.swing.*
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class AgentWritesTest {
    @get:Rule val temp = TemporaryFolder()

    @Test fun decisionsAreLocalAndDoNotOverwriteContent() {
        val book = BookDraft(title = "书", chapters = listOf(DraftChapter(title = "第一章", summary = "旧梗概")),
            outlines = listOf(DraftOutline(title = "白露", category = "CHARACTER")))
        val rows = listOf(
            ChatProposal(CHAPTERS, "", "第一章", "替换"),
            ChatProposal(OUTLINES, "人设", "白露", "替换"),
            ChatProposal(BODY, "", "第二章", "原文"),
            ChatProposal(CHAPTERS, "", "第三章", "新梗概"),
            ChatProposal(CHAPTERS, "", "重名", "A"),
            ChatProposal(CHAPTERS, "一", "重名", "B"),
            ChatProposal(OUTLINES, "人设", "青禾", "新增")
        )
        assertTrue(automaticRows(AgentWritePolicy.ASK_EVERY_TIME, book, rows).isEmpty())
        assertTrue(automaticRows(AgentWritePolicy.BATCH_CONFIRM, book, rows).isEmpty())
        assertEquals(setOf(3, 6), automaticRows(AgentWritePolicy.AUTO_ALLOW_NORMAL, book, rows))
        assertEquals(BODY, inlineCalls("""{"chapterName":"第一章","content":"草稿"}""").single().name)
    }

    @Test fun permissionsAreIndependentOfOrdinaryChatAndSurviveReload() {
        val root = temp.newFolder().toPath()
        val store = AssistantStore(root, null, true)
        val data = store.load()
        assertEquals(AgentWritePolicy.ASK_EVERY_TIME, data.writePolicy)
        for (policy in AgentWritePolicy.entries) {
            store.save(data.copy(writePolicy = policy))
            assertEquals(policy, AssistantStore(root, null, true).load().writePolicy)
            assertEquals(AgentWritePolicy.ASK_EVERY_TIME, AssistantStore(root, null).load().writePolicy)
        }
    }

    @Test fun overlayCoversBothEdgesAndCentersCard() = SwingUtilities.invokeAndWait {
        val card = JPanel().apply { preferredSize = Dimension(460, 300) }
        val overlay = StudioOverlay(card, null, Color(0, 0, 0, 80)) {}
        for (width in listOf(750, 1400)) {
            overlay.setSize(width, 720)
            overlay.doLayout()
            assertEquals(width / 2, card.x + card.width / 2)
            assertEquals(360, card.y + card.height / 2)
            val image = BufferedImage(width, 720, BufferedImage.TYPE_INT_ARGB)
            val g = image.createGraphics()
            overlay.paint(g)
            g.dispose()
            for (x in listOf(0, width - 1)) assertEquals(80, image.getRGB(x, 360) ushr 24)
        }
    }

    @Test fun menuItemsHaveAnUnbrokenSwingSelectionPath() = SwingUtilities.invokeAndWait {
        setupUi()
        var clicked = false
        val popup = studioMenu(studioColors(), listOf(StudioMenuEntry.Item("工具") {},
            StudioMenuEntry.Separator, StudioMenuEntry.Item("任务列表") { clicked = true }))
        assertEquals(2, popup.subElements.filterIsInstance<JMenuItem>().size)
        val item = popup.getComponent(2) as JMenuItem
        assertSame(popup, item.parent)
        item.doClick(0)
        assertTrue(clicked)
    }
}
