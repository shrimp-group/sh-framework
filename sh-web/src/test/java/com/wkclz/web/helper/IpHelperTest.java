package com.wkclz.web.helper;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * IP 解析测试（MockHttpServletRequest，不依赖真实容器）
 *
 * @author shrimp
 */
@DisplayName("IpHelper 测试")
class IpHelperTest {

    @Test
    @DisplayName("getUpstreamIp 返回 remoteAddr")
    void getUpstreamIpReturnsRemoteAddr() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setRemoteAddr("10.0.0.1");
        assertEquals("10.0.0.1", IpHelper.getUpstreamIp(request));
    }

    @Test
    @DisplayName("XFF 多段时取最右侧可信段，伪造最左段不生效")
    void getOriginIpTakesRightmostTrustedSegment() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setRemoteAddr("192.168.1.10");
        // 客户端伪造 1.2.3.4，可信代理追加真实来源 203.0.113.9
        request.addHeader("x-forwarded-for", "1.2.3.4, 203.0.113.9");
        assertEquals("203.0.113.9", IpHelper.getOriginIp(request));
    }

    @Test
    @DisplayName("XFF 右侧含 unknown 时跳过取第一个有效地址")
    void getOriginIpSkipsUnknownSegments() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setRemoteAddr("192.168.1.10");
        request.addHeader("x-forwarded-for", "1.2.3.4, unknown, 203.0.113.9");
        assertEquals("203.0.113.9", IpHelper.getOriginIp(request));
    }

    @Test
    @DisplayName("XFF 单段直通")
    void getOriginIpSingleSegment() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setRemoteAddr("192.168.1.10");
        request.addHeader("x-forwarded-for", "203.0.113.7");
        assertEquals("203.0.113.7", IpHelper.getOriginIp(request));
    }

    @Test
    @DisplayName("无 XFF 时回退 remoteAddr")
    void getOriginIpFallsBackToRemoteAddr() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setRemoteAddr("192.168.1.10");
        assertEquals("192.168.1.10", IpHelper.getOriginIp(request));
    }

}
