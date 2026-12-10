package com.yanny.alicompat.accessor;

import com.yanny.ali.api.IServerUtils;
import com.yanny.ali.api.Prob;

public interface IConditionProbability {
    Prob getProbability(IServerUtils utils);
}
