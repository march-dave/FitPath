package fitpath.desktop

import fitpath.Place
import java.awt.*
import javax.swing.JPanel

internal enum class SceneTab(val title: String) {
    DOOR("Doorway"), CORNER("L-turn"), ELEVATOR("Elevator"), HANDS("Hands")
}

internal fun Graphics2D.tabs(width: Int, selected: SceneTab, hit: (SceneTab,Rectangle)->Unit) {
    val start=width/2-208
    round(start-4,12,424,44,13,PAPER)
    for ((i,tab) in SceneTab.entries.withIndex()) {
        val x=start+104*i
        val active=selected==tab
        if (active) round(x,16,104,36,10,INK)
        val tint=if (active) WHITE else MUTED
        if(tab==SceneTab.HANDS) drawHand(x+21,34,18,tint,false)
        label(tab.title,x+if(tab==SceneTab.HANDS) 62 else 52,34,15,tint,true,.5)
        hit(tab,Rectangle(x,16,104,36))
    }
}

internal class Workspace(startInHands:Boolean=false): JPanel(CardLayout()) {
    private val door=Studio()
    private val pivot=PivotStudio()
    private val hands=HandsStudio()
    private var scene=SceneTab.CORNER

    init {
        preferredSize=Dimension(1280,820)
        add(pivot,"route")
        add(door,"door")
        add(hands,"hands")
        door.navigate=::showScene
        pivot.navigate=::showScene
        hands.navigate=::showScene
        if(startInHands) showScene(SceneTab.HANDS)
    }

    private fun showScene(tab:SceneTab) {
        if (scene==tab) return
        if (scene==SceneTab.HANDS) hands.leave()
        if (scene==SceneTab.DOOR) door.leaveDoor()
        pivot.pause()
        val cards=layout as CardLayout
        when(tab) {
            SceneTab.DOOR -> {
                cards.show(this,"door")
                door.enterDoor()
            }
            SceneTab.HANDS -> {
                hands.enter(pivot.spec)
                cards.show(this,"hands")
            }
            else -> {
                pivot.place(if (tab==SceneTab.CORNER) Place.CORNER else Place.ELEVATOR)
                cards.show(this,"route")
            }
        }
        scene=tab
        focusScene()
    }
    fun focusScene() { components.firstOrNull { it.isVisible }?.requestFocusInWindow() }
    fun shutdown() { hands.leave() }
}
