package com.wkclz.web.filter;

import jakarta.servlet.ServletException;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import java.io.IOException;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 探测路径快速短路过滤器测试
 */
class ProbePathFilterTest {

    private static final String PREFIXES = "/.git,/.svn,/.hg,/.ds_store,/.idea,/.vscode,/.env,"
        + "/wp-admin,/wp-login,/wordpress,/phpmyadmin,/pma,/cgi-bin,/manager/html,"
        + "/owa,/autodiscover,/vendor/phpunit,/solr,/jenkins,/kibana,/console";
    private static final String ALLOW_SUFFIXES =
        "ico,png,jpg,jpeg,gif,svg,webp,js,mjs,css,woff,woff2,ttf,eot,otf,map,txt,xml,json,yml,yaml,html,htm";

    private ProbePathFilter defaultFilter() {
        return new ProbePathFilter(true, true, PREFIXES, ALLOW_SUFFIXES, "");
    }

    @Test
    void shouldBlockRootPathOnly() throws ServletException, IOException {
        assertEquals(404, readStatus("/"));
        assertEquals(404, readStatus("//"));
        assertEquals(200, readStatus("/api/users"));
    }

    @Test
    void shouldNotBlockRootWhenDisabled() throws ServletException, IOException {
        ProbePathFilter filter = new ProbePathFilter(false, true, PREFIXES, ALLOW_SUFFIXES, "");
        assertEquals(200, readStatus(filter, "/"));
    }

    private int readStatus(ProbePathFilter filter, String uri) throws ServletException, IOException {
        MockHttpServletResponse response = new MockHttpServletResponse();
        filter.doFilter(new MockHttpServletRequest("GET", uri), response, new MockFilterChain());
        return response.getStatus();
    }

    private int readStatus(String uri) throws ServletException, IOException {
        return readStatus(defaultFilter(), uri);
    }

    @Test
    void shouldBlockProbePathAndNotInvokeChain() throws ServletException, IOException {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/public/phpinfo.php");
        MockHttpServletResponse response = new MockHttpServletResponse();
        MockFilterChain chain = new MockFilterChain();

        defaultFilter().doFilter(request, response, chain);

        assertEquals(404, response.getStatus());
        assertNull(chain.getRequest());
    }

    @Test
    void shouldBlockAnyDottedPathNotWhitelisted() throws ServletException, IOException {
        assertEquals(404, readStatus("/api/v1.0/users"));
        assertEquals(404, readStatus("/unknown.unknown"));
        assertEquals(200, readStatus("/api/users"));
    }

    @Test
    void shouldBeCaseInsensitive() throws ServletException, IOException {
        assertEquals(404, readStatus("/public/info.ASP"));
        assertEquals(404, readStatus("/WP-ADMIN"));
    }

    @Test
    void shouldBlockHiddenVersionControlPaths() throws ServletException, IOException {
        assertEquals(404, readStatus("/.git/config"));
        assertEquals(404, readStatus("/.env"));
        assertEquals(404, readStatus("/.DS_Store"));
    }

    @Test
    void shouldBlockAdminProbePrefixes() throws ServletException, IOException {
        assertEquals(404, readStatus("/wp-admin/setup"));
        assertEquals(404, readStatus("/vendor/phpunit/eval-stdin.php"));
        assertEquals(404, readStatus("/manager/html"));
    }

    @Test
    void shouldNotMatchPrefixInMiddleOfPath() throws ServletException, IOException {
        assertEquals(200, readStatus("/api/wp-admin-helper"));
    }

    @Test
    void shouldPassLegitStaticResource() throws ServletException, IOException {
        assertEquals(200, readStatus("/static/logo.png"));
        assertEquals(200, readStatus("/favicon.ico"));
        assertEquals(200, readStatus("/js/app.js"));
        assertEquals(200, readStatus("/docs/readme.md.txt"));
    }

    @Test
    void shouldIgnoreQueryString() throws ServletException, IOException {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/setup.exe");
        request.setQueryString("next=1");
        MockHttpServletResponse response = new MockHttpServletResponse();
        MockFilterChain chain = new MockFilterChain();

        defaultFilter().doFilter(request, response, chain);

        assertEquals(404, response.getStatus());
        assertNull(chain.getRequest());
    }

    @Test
    void shouldPassWhitelistedPrefix() throws ServletException, IOException {
        ProbePathFilter filter = new ProbePathFilter(true, true,
            PREFIXES, ALLOW_SUFFIXES, "/api/v1.0,/files");

        assertEquals(200, readStatus(filter, "/api/v1.0/users"));
        assertEquals(200, readStatus(filter, "/files/report.pdf"));
        assertEquals(404, readStatus(filter, "/api/v2.0/users"));
    }

    @Test
    void shouldPassDottedPathWhenBlockDottedDisabled() throws ServletException, IOException {
        ProbePathFilter filter = new ProbePathFilter(true, false,
            PREFIXES, ALLOW_SUFFIXES, "");

        assertEquals(200, readStatus(filter, "/a.exe"));
        assertEquals(200, readStatus(filter, "/api/v1.0/users"));
        assertEquals(404, readStatus(filter, "/wp-admin/setup"));
    }

    @Test
    void shouldPassNormalRequest() throws ServletException, IOException {
        MockHttpServletResponse response = new MockHttpServletResponse();
        MockFilterChain chain = new MockFilterChain();

        defaultFilter().doFilter(new MockHttpServletRequest("GET", "/api/users"), response, chain);

        assertEquals(200, response.getStatus());
        assertTrue(chain.getRequest() != null);
    }
}
