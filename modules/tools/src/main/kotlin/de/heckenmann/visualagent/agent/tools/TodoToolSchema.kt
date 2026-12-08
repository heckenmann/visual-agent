package de.heckenmann.visualagent.agent.tools

/** Provider-portable input contract; the handler remains the source of validation and permissions. */
internal val TODO_INPUT_SCHEMA =
    """
    {
      "type":"object",
      "properties":{
        "action":{
          "type":"string",
          "enum":["list","count","add","update","complete","cancel","start","start-all","stop","stop-all","remove","reorder","get-result","get-contract","get-attempts"],
          "default":"list"
        },
        "id":{"type":"string","description":"Todo ID. Required for update, complete, cancel, start, stop, remove, reorder, get-result, get-contract and get-attempts."},
        "description":{"type":"string","description":"Short work description; required for add and optional for update."},
        "assignedAgentId":{"type":["string","null"],"description":"Existing sub-agent ID required for add. For update, omit to retain or pass null to clear."},
        "status":{"type":"string","description":"Optional for update: PENDING, IN_PROGRESS, COMPLETED or CANCELLED."},
        "position":{"type":"integer","description":"Zero-based destination for reorder. Specify position or before."},
        "before":{"type":"string","description":"Reference todo ID for reorder when position is omitted."},
        "offset":{"type":"integer","default":0,"description":"Zero-based offset for get-attempts."},
        "contract":{"type":["object","null"],"description":"Execution contract for add or update. On update, omit to retain or pass null to clear."}
      },
      "additionalProperties":true
    }
    """.trimIndent()
