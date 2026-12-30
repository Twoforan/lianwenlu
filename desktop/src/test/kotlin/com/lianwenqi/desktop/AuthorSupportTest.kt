package com.lianwenqi.desktop

import java.awt.Container
import javax.swing.JButton
import javax.swing.JLabel
import javax.swing.SwingUtilities
import org.junit.Assert.*
import org.junit.Test

class AuthorSupportTest {
    private fun Container.children(): List<Container> =
        components.filterIsInstance<Container>().flatMap { listOf(it) + it.children() }

    @Test fun contactFitsUpdatePanelAndOnlyCopiesTheNumberOnClick() = SwingUtilities.invokeAndWait {
        var copied: String? = null
        val panel = authorSupportPanel { copied = it }
        panel.setSize(506, 86)
        panel.doLayout()
        val controls = panel.children().onEach { it.doLayout() }
        assertNull(copied)
        assertTrue(controls.none { it.name == "author.wechat" })
        assertTrue(controls.filterIsInstance<JLabel>().any { it.text == "验证答案：炼文炉" })
        val buttons = controls.filterIsInstance<JButton>()
        assertTrue(buttons.single { it.text == "支持作者" }.width >= 70)
        val qq = buttons.single { it.name == "author.qq" }
        assertEquals("1983845064", qq.text)
        qq.doClick(0)
        assertEquals(qq.text, copied)
        assertTrue(controls.filterIsInstance<JLabel>().any { it.text == "已复制作者 QQ" })
    }

    @Test fun clipboardFailureKeepsTheNumberVisible() = SwingUtilities.invokeAndWait {
        val controls = authorSupportPanel { error("busy") }.children()
        val qq = controls.filterIsInstance<JButton>().single { it.name == "author.qq" }
        qq.doClick(0)
        assertEquals("1983845064", qq.text)
        assertTrue(controls.filterIsInstance<JLabel>().any { it.text.contains("剪贴板不可用") })
    }

    @Test fun supportUsesBundledQrAndExplainsVoluntaryContributions() = SwingUtilities.invokeAndWait {
        val labels = authorSupportContent().children().filterIsInstance<JLabel>()
        val code = labels.single { it.name == "author.wechat" }
        assertEquals("作者微信收款码", code.accessibleContext.accessibleName)
        assertTrue(code.icon.iconWidth > 0 && code.icon.iconHeight > 0)
        assertTrue(labels.any { it.text.orEmpty().contains("赞赏完全自愿") && it.text.contains("不附带额外权益") })
    }
}
