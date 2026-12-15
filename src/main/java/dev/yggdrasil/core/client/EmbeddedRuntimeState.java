package dev.yggdrasil.core.client;

import dev.yggdrasil.core.engine.CompiledRevision;
import dev.yggdrasil.core.engine.RuleEngine;

/**
 * Immutable runtime snapshot bundle swapped atomically inside {@link YggdrasilEmbeddedClient}.
 */
record EmbeddedRuntimeState(
    RuntimeModelSnapshot snapshot,
    CompiledRevision compiledRevision,
    RuleEngine ruleEngine
) {}
