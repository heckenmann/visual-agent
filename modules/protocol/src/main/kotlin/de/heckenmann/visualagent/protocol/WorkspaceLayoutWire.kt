package de.heckenmann.visualagent.protocol

import de.heckenmann.visualagent.protocol.v1.DesktopLayoutPosition
import de.heckenmann.visualagent.protocol.v1.DesktopLayoutSize
import de.heckenmann.visualagent.protocol.v1.DesktopLayoutWindow
import de.heckenmann.visualagent.protocol.v1.WorkspaceLayoutReportResponse

/** Maps a workspace snapshot to its gRPC response, preserving absent geometry. */
fun WorkspaceLayoutSnapshot.toWire(): WorkspaceLayoutReportResponse =
    WorkspaceLayoutReportResponse
        .newBuilder()
        .apply {
            this@toWire.stage?.let { stage = it.toWire() }
            this@toWire.stagePosition?.let { stagePosition = it.toWire() }
            this@toWire.desktop?.let { desktop = it.toWire() }
            addAllWindows(this@toWire.windows.map(LayoutWindowState::toWire))
        }.build()

/** Reconstructs a workspace snapshot from the gRPC response. */
fun WorkspaceLayoutReportResponse.toSnapshot(): WorkspaceLayoutSnapshot =
    WorkspaceLayoutSnapshot(
        stage = stage.takeIf { hasStage() }?.toLayoutSize(),
        stagePosition = stagePosition.takeIf { hasStagePosition() }?.toLayoutPosition(),
        desktop = desktop.takeIf { hasDesktop() }?.toLayoutSize(),
        windows = windowsList.map(DesktopLayoutWindow::toLayoutWindow),
    )

/** Encodes layout dimensions. */
fun LayoutSize.toWire(): DesktopLayoutSize =
    DesktopLayoutSize
        .newBuilder()
        .setWidth(width)
        .setHeight(height)
        .build()

/** Decodes layout dimensions. */
fun DesktopLayoutSize.toLayoutSize(): LayoutSize = LayoutSize(width, height)

/** Encodes the desktop coordinates of the main window. */
fun LayoutPosition.toWire(): DesktopLayoutPosition =
    DesktopLayoutPosition
        .newBuilder()
        .setX(x)
        .setY(y)
        .build()

/** Decodes the desktop coordinates of the main window. */
fun DesktopLayoutPosition.toLayoutPosition(): LayoutPosition = LayoutPosition(x, y)

/** Encodes the state of one workspace panel. */
fun LayoutWindowState.toWire(): DesktopLayoutWindow =
    DesktopLayoutWindow
        .newBuilder()
        .setId(id)
        .setOrder(order)
        .setVisible(visible)
        .setPreferredWidth(preferredWidth)
        .build()

/** Decodes the state of one workspace panel. */
fun DesktopLayoutWindow.toLayoutWindow(): LayoutWindowState = LayoutWindowState(id, order, visible, preferredWidth)
