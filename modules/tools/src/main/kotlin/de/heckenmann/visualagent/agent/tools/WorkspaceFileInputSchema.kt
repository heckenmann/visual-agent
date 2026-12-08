package de.heckenmann.visualagent.agent.tools

import kotlinx.serialization.json.JsonPrimitive

/** Provider-facing argument shapes; action validation remains in the tool handler. */
internal val WORKSPACE_FILE_INPUT_SCHEMA =
    """
    {
      "type":"object",
      "properties":{
        "action":{"type":"string","enum":[${workspaceFileActions.joinToString(",") { JsonPrimitive(it).toString() }}],"default":"list"},
        "rootId":{"type":"string","description":"Managed workspace or opaque grant from listRoots."},
        "path":{"type":"string","description":"Relative path under the selected root."},
        "id":{"type":"string","description":"Managed file ID for managed-file actions; a relative path is usually accepted instead."},
        "parentDirectory":{"type":"string","description":"Optional managed parent for createDirectory with name."},
        "name":{"type":"string","description":"Directory name for managed createDirectory."},
        "query":{"type":"string","description":"Required for search and grep."},
        "entryType":{"type":"string","enum":["file","directory"],"description":"Optional search filter."},
        "mimeType":{"type":"string","description":"Optional file-type search filter; not for directories."},
        "pattern":{"type":"string","description":"Required for glob."},
        "content":{"type":"string","description":"Required for writeText."},
        "oldText":{"type":"string","description":"Required for edit; must occur exactly once."},
        "newText":{"type":"string","description":"Replacement for edit; may be empty."},
        "sourceRootId":{"type":"string","description":"Required root for copy or move source."},
        "sourcePath":{"type":"string","description":"Required copy or move source path."},
        "targetRootId":{"type":"string","description":"Required root for copy or move target."},
        "targetPath":{"type":"string","description":"Required copy or move destination path."},
        "recursive":{"type":"boolean","default":false,"description":"Explicitly enable recursive deletion."},
        "page":{"type":"integer","default":1,"description":"One-based page for renderPdfPage."},
        "prompt":{"type":"string","description":"Required for analyzeFile and analyzeImage."}
      },
      "additionalProperties":true
    }
    """.trimIndent()
