package com.yanny.ali.plugin.common.chance;

import com.yanny.ali.api.Guarded;

record Step(Guarded owner, boolean passes, boolean sibling) {
}
