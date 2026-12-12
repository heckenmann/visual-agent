package de.heckenmann.visualagent.canvas

import de.heckenmann.visualagent.model.CanvasMindMapAction
import de.heckenmann.visualagent.model.CanvasMindMapCommand
import de.heckenmann.visualagent.model.CanvasMindMapNodeInput
import de.heckenmann.visualagent.protocol.CanvasEdit
import de.heckenmann.visualagent.protocol.CanvasFigureTransform
import org.junit.jupiter.api.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

class CanvasMindMapTest {
    @Test
    fun `nested creation projects one stable hierarchy and persists through restart and named documents`() =
        withCanvasService { service, workspace ->
            val created =
                service.applyMindMapCommand(
                    CanvasMindMapCommand(
                        action = CanvasMindMapAction.CREATE,
                        root =
                            CanvasMindMapNodeInput(
                                "Plan",
                                children =
                                    listOf(
                                        CanvasMindMapNodeInput("Build", children = listOf(CanvasMindMapNodeInput("Test"))),
                                        CanvasMindMapNodeInput("Ship"),
                                    ),
                            ),
                    ),
                )
            val map = created.mindMaps.single()
            val build = map.nodes.single { it.text == "Build" }
            val test = map.nodes.single { it.text == "Test" }
            val saved = service.saveDocument("mind-map")

            assertEquals(build.id, test.parentId)
            assertEquals(map.rootNodeId, build.parentId)
            assertEquals(1L, created.revision)
            assertEquals(created.figures.size, created.figures.count { it.mindMapId == map.id })
            assertEquals(map, InMemoryCanvasService(workspace).snapshot().mindMaps.single())

            service.clear()
            val opened = service.openDocument(saved.id, null)
            assertEquals(map, opened.mindMaps.single())
            assertEquals(created.figures.size, opened.figures.size)
        }

    @Test
    fun `node actions preserve identity and reject cyclic reparent without mutation`() =
        withCanvasService { service, _ ->
            var snapshot =
                service.applyMindMapCommand(
                    CanvasMindMapCommand(CanvasMindMapAction.CREATE, root = CanvasMindMapNodeInput("Root")),
                )
            val map = snapshot.mindMaps.single()
            val root = map.nodes.single()
            snapshot =
                service.applyMindMapCommand(
                    CanvasMindMapCommand(CanvasMindMapAction.ADD_CHILD, mapId = map.id, nodeId = root.id, text = "Child"),
                )
            val child =
                snapshot.mindMaps
                    .single()
                    .nodes
                    .single { it.text == "Child" }
            snapshot =
                service.applyMindMapCommand(
                    CanvasMindMapCommand(CanvasMindMapAction.ADD_CHILD, mapId = map.id, nodeId = child.id, text = "Leaf"),
                )
            val leaf =
                snapshot.mindMaps
                    .single()
                    .nodes
                    .single { it.text == "Leaf" }
            val beforeInvalidEdit = snapshot

            assertFailsWith<IllegalArgumentException> {
                service.applyMindMapCommand(
                    CanvasMindMapCommand(CanvasMindMapAction.REPARENT_NODE, mapId = map.id, nodeId = child.id, parentId = leaf.id),
                )
            }
            assertEquals(beforeInvalidEdit, service.snapshot())

            val collapsed =
                service.applyMindMapCommand(
                    CanvasMindMapCommand(CanvasMindMapAction.TOGGLE_COLLAPSED, mapId = map.id, nodeId = child.id),
                )
            assertTrue(
                collapsed.mindMaps
                    .single()
                    .nodes
                    .single { it.id == child.id }
                    .collapsed,
            )
            assertTrue(collapsed.figures.any { it.content.contains("▸") })
            assertNotEquals(snapshot.figureCount, collapsed.figureCount)
            val renamed =
                service.applyMindMapCommand(
                    CanvasMindMapCommand(CanvasMindMapAction.UPDATE_NODE, mapId = map.id, nodeId = child.id, text = "Renamed"),
                )
            assertEquals(
                child.id,
                renamed.mindMaps
                    .single()
                    .nodes
                    .single { it.text == "Renamed" }
                    .id,
            )
        }

    @Test
    fun `mind-map edits share bounded server undo and redo history`() =
        withCanvasService { service, workspace ->
            val created =
                service.applyMindMapCommand(
                    CanvasMindMapCommand(CanvasMindMapAction.CREATE, root = CanvasMindMapNodeInput("Root")),
                )
            val root =
                created.mindMaps
                    .single()
                    .nodes
                    .single()
            val added =
                service.applyMindMapCommand(
                    CanvasMindMapCommand(
                        CanvasMindMapAction.ADD_CHILD,
                        mapId = created.mindMaps.single().id,
                        nodeId = root.id,
                        text = "Child",
                    ),
                )

            val undone = service.undo()
            assertEquals(
                listOf("Root"),
                undone.mindMaps
                    .single()
                    .nodes
                    .map { it.text },
            )
            assertTrue(undone.canRedo)
            assertEquals(added.revision + 1, undone.revision)
            assertEquals(undone.figures, InMemoryCanvasService(workspace).snapshot().figures)

            val redone = service.redo()
            assertEquals(
                listOf("Root", "Child"),
                redone.mindMaps
                    .single()
                    .nodes
                    .map { it.text },
            )
            assertTrue(redone.canUndo)
            assertEquals(redone.figures, InMemoryCanvasService(workspace).snapshot().figures)
        }

    @Test
    fun `dragging a node persists its offset and dropping on a sibling reorders it`() =
        withCanvasService { service, workspace ->
            val created =
                service.applyMindMapCommand(
                    CanvasMindMapCommand(
                        CanvasMindMapAction.CREATE,
                        root =
                            CanvasMindMapNodeInput(
                                "Root",
                                children = listOf(CanvasMindMapNodeInput("First"), CanvasMindMapNodeInput("Second")),
                            ),
                    ),
                )
            val map = created.mindMaps.single()
            val first = map.nodes.single { it.text == "First" }
            val second = map.nodes.single { it.text == "Second" }
            val firstCard = created.figures.single { it.mindMapNodeId == first.id && it.mindMapRole == "node-card" }
            val secondCard = created.figures.single { it.mindMapNodeId == second.id && it.mindMapRole == "node-card" }
            val dragged =
                service.moveFigure(firstCard.index, 40.0, 30.0)
            val movedNode =
                dragged.mindMaps
                    .single()
                    .nodes
                    .single { it.id == first.id }
            assertEquals(40.0, movedNode.offsetX)
            assertEquals(30.0, movedNode.offsetY)
            assertEquals(dragged.figures, InMemoryCanvasService(workspace).snapshot().figures)

            val latestFirst = dragged.figures.single { it.mindMapNodeId == first.id && it.mindMapRole == "node-card" }
            val latestSecond = dragged.figures.single { it.mindMapNodeId == second.id && it.mindMapRole == "node-card" }
            val reordered =
                service.applyEdit(
                    CanvasEdit(
                        revision = dragged.revision,
                        selection = setOf(latestSecond.index),
                        transforms =
                            listOf(
                                CanvasFigureTransform(
                                    index = latestSecond.index,
                                    x = latestFirst.x,
                                    y = latestFirst.y,
                                    width = latestSecond.width,
                                    height = latestSecond.height,
                                ),
                            ),
                    ),
                )
            assertEquals(
                listOf(second.id, first.id),
                reordered.mindMaps
                    .single()
                    .nodes
                    .filter {
                        it.parentId == map.rootNodeId
                    }.sortedBy { it.order }
                    .map { it.id },
            )
            val reset =
                service.applyMindMapCommand(
                    CanvasMindMapCommand(CanvasMindMapAction.RELAYOUT, mapId = map.id, nodeId = map.rootNodeId),
                )
            assertTrue(
                reset.mindMaps
                    .single()
                    .nodes
                    .all { it.offsetX == 0.0 && it.offsetY == 0.0 },
            )
            val rootCard = reset.figures.single { it.mindMapNodeId == map.rootNodeId && it.mindMapRole == "node-card" }
            val movedMap = service.moveFigure(rootCard.index, 18.0, 9.0)
            assertTrue(
                movedMap.mindMaps
                    .single()
                    .nodes
                    .all { it.offsetX == 18.0 && it.offsetY == 9.0 },
            )
        }

    @Test
    fun `layout is deterministic and separates visible nested nodes`() {
        val service = createMindMapForLayout()
        val first = CanvasMindMapLayout.layout(service)
        val second = CanvasMindMapLayout.layout(service)

        assertEquals(first, second)
        assertEquals(service.nodes.size, first.size)
        first.values.forEachIndexed { index, bounds ->
            first.values.drop(index + 1).forEach { other ->
                assertTrue(
                    bounds.x + bounds.width <= other.x ||
                        other.x + other.width <= bounds.x ||
                        bounds.y + bounds.height <= other.y ||
                        other.y + other.height <= bounds.y,
                )
            }
        }
    }

    private fun createMindMapForLayout(): de.heckenmann.visualagent.model.CanvasMindMap {
        var result: de.heckenmann.visualagent.model.CanvasMindMap? = null
        withCanvasService { service, _ ->
            result =
                service
                    .applyMindMapCommand(
                        CanvasMindMapCommand(
                            action = CanvasMindMapAction.CREATE,
                            root =
                                CanvasMindMapNodeInput(
                                    "Root",
                                    children =
                                        List(
                                            5,
                                        ) { index ->
                                            CanvasMindMapNodeInput(
                                                "Branch $index",
                                                children = List(3) { child -> CanvasMindMapNodeInput("Child $child") },
                                            )
                                        },
                                ),
                        ),
                    ).mindMaps
                    .single()
        }
        return checkNotNull(result)
    }
}
