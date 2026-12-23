package com.wkclz.web.helper;

import jakarta.servlet.http.HttpServletRequest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.net.InetAddress;
import java.net.UnknownHostException;

/**
 * Description:
 * Created: wangkaicun @ 2017-10-21 上午12:41
 */
public class IpHelper {
    private static final Logger logger = LoggerFactory.getLogger(IpHelper.class);

    public static String getUpstreamIp(HttpServletRequest req){
        String remoteAddr = req.getRemoteAddr();
        return remoteAddr;
    }

    public static String getOriginIp(HttpServletRequest req) {
        String ipAddress = req.getHeader("x-forwarded-for");
        if (ipAddress == null || ipAddress.isEmpty() || "unknown".equalsIgnoreCase(ipAddress)) {
            ipAddress = req.getHeader("Proxy-Client-IP");
        }
        if (ipAddress == null || ipAddress.isEmpty() || "unknown".equalsIgnoreCase(ipAddress)) {
            ipAddress = req.getHeader("WL-Proxy-Client-IP");
        }
        if (ipAddress == null || ipAddress.isEmpty() || "unknown".equalsIgnoreCase(ipAddress)) {
            ipAddress = req.getRemoteAddr();
            if ("127.0.0.1".equals(ipAddress) || "0:0:0:0:0:0:0:1".equals(ipAddress)) {
                // 根据网卡取本机配置的IP
                InetAddress inet = null;
                try {
                    inet = InetAddress.getLocalHost();
                } catch (UnknownHostException e) {
                    logger.error(e.getMessage(), e);
                }
                ipAddress = inet == null ? null : inet.getHostAddress();
            }
        }
        // 对于通过多个代理的情况，最右段由可信代理写入，从右往左取第一个非 unknown 地址，防客户端伪造最左段
        if (ipAddress != null && ipAddress.contains(",")) {
            String[] segments = ipAddress.split(",");
            String trusted = null;
            for (int i = segments.length - 1; i >= 0; i--) {
                String candidate = segments[i].trim();
                if (!candidate.isEmpty() && !"unknown".equalsIgnoreCase(candidate)) {
                    trusted = candidate;
                    break;
                }
            }
            ipAddress = trusted != null ? trusted : segments[0].trim();
        }
        return ipAddress;
    }

}
