package fitpath.desktop

import java.awt.*
import javax.swing.*

fun main() {
    System.setProperty("apple.awt.application.name","FitPath Hands")
    SwingUtilities.invokeLater {
        UIManager.setLookAndFeel(UIManager.getSystemLookAndFeelClassName())
        val logo=appIcon()
        if (Taskbar.isTaskbarSupported() && Taskbar.getTaskbar().isSupported(Taskbar.Feature.ICON_IMAGE)) {
            Taskbar.getTaskbar().iconImage=logo
        }
        val studio=Workspace(startInHands=true)
        JFrame("FitPath Hands").apply {
            defaultCloseOperation=WindowConstants.EXIT_ON_CLOSE
            iconImage=logo
            contentPane=studio
            addWindowListener(object: java.awt.event.WindowAdapter() {
                override fun windowClosing(e:java.awt.event.WindowEvent) { studio.shutdown() }
                override fun windowIconified(e:java.awt.event.WindowEvent) { studio.shutdown() }
            })
            pack()
            minimumSize=Dimension(974,668+insets.top+insets.bottom)
            val bounds=GraphicsEnvironment.getLocalGraphicsEnvironment().maximumWindowBounds
            setSize(minOf(width,bounds.width),minOf(height,bounds.height))
            setLocationRelativeTo(null)
            isVisible=true
            studio.focusScene()
        }
    }
}
