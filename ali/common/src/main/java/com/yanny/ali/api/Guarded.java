package com.yanny.ali.api;

public sealed interface Guarded permits LootModel, LootModel.Pool {
    Prob guard();
}
