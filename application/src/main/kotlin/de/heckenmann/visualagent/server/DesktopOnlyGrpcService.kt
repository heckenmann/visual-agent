package de.heckenmann.visualagent.server

import io.grpc.BindableService

/** Identifies RPC services that must never be mounted on a network listener. */
interface DesktopOnlyGrpcService : BindableService
