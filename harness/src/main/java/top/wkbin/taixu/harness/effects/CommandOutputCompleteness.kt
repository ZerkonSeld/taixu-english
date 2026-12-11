package top.wkbin.taixu.harness.effects

/** Runtime capture limits must not be relabelled as a complete output by the final spill hint. */
internal fun hasIncompleteCommandOutput(output: String): Boolean = listOf(
    "[Output save hit the limit: ", "[Full output cache", "[Output pipe was not fully drained,", "[Process output truncated: ",
).any(output::contains)
