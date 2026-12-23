package com.wkclz.tool.utils;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 密码强度校验测试
 *
 * @author shrimp
 */
@DisplayName("CheckPwdUtil 测试")
class CheckPwdUtilTest {

    @Test
    @DisplayName("含空格密码打分与去空格密码一致（length 以去空格后为准）")
    void scoreWithSpacesEqualsStripped() {
        String withSpaces = "Ab1c de!f";
        String stripped = "Ab1cde!f";
        assertEquals(CheckPwdUtil.checkPwdTopLevel(stripped), CheckPwdUtil.checkPwdTopLevel(withSpaces));
    }

    @Test
    @DisplayName("null 密码安全返回 0 分不 NPE")
    void nullPasswordReturnsZero() {
        assertEquals(0, CheckPwdUtil.checkPwdTopLevel(null));
        assertEquals(0, CheckPwdUtil.checkPwd(null));
    }

    @Test
    @DisplayName("中低强度校验：仅数字/仅字母不合格，两种元素合格")
    void checkPwdTypes() {
        assertEquals(0, CheckPwdUtil.checkPwd("123456"));
        assertEquals(0, CheckPwdUtil.checkPwd("abcdef"));
        assertEquals(100, CheckPwdUtil.checkPwd("abc123"));
    }

    @Test
    @DisplayName("高强度校验：长度不足 8 或元素单一得 0 分，元素齐全的密码得分大于 0")
    void checkPwdTopLevelGrading() {
        // 长度不足且元素少于 4 种
        assertEquals(0, CheckPwdUtil.checkPwdTopLevel("ab1"));
        // 仅小写字母，不满足最低要求
        assertEquals(0, CheckPwdUtil.checkPwdTopLevel("abcdefgh"));
        // 仅数字
        assertEquals(0, CheckPwdUtil.checkPwdTopLevel("12345678"));
        // 大小写+数字+符号齐全且长度达标，减分后仍大于 0
        assertTrue(CheckPwdUtil.checkPwdTopLevel("Ab1cde!fgh") > 0);
        assertTrue(CheckPwdUtil.checkPwdTopLevel("Ab1cde!fg") > 0);
    }

}
