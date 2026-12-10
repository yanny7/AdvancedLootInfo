package com.yanny.alicompat.test;

import com.yanny.ali.test.TooltipTestSuite;
import org.junit.platform.suite.api.BeforeSuite;
import org.junit.platform.suite.api.SelectClasses;
import org.junit.platform.suite.api.Suite;

@Suite
@SelectClasses({
        GlmNodeUtilsTest.class,
        PluginUtilsTest.class
})
public class AccessorTestSuite {
    @BeforeSuite
    static void beforeAllTests() throws NoSuchFieldException, IllegalAccessException {
        TooltipTestSuite.beforeAllTests();
    }
}
