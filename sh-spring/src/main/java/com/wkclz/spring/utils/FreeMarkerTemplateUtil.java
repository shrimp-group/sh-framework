package com.wkclz.spring.utils;


import com.wkclz.core.exception.SystemException;
import freemarker.cache.ClassTemplateLoader;
import freemarker.cache.StringTemplateLoader;
import freemarker.template.Configuration;
import freemarker.template.Template;
import freemarker.template.TemplateException;
import freemarker.template.TemplateExceptionHandler;
import org.apache.commons.lang3.StringUtils;
import org.springframework.ui.freemarker.FreeMarkerTemplateUtils;

import java.io.File;
import java.io.IOException;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;

/**
 * FreeMarker 模板工具
 *
 * <p>classpath 模板与目录模板使用相互隔离的 Configuration，目录调用不劫持全局加载器；
 * 模板缓存默认开启，模板文件热更新后可调 clearCache()。
 *
 * @author shrimp
 */
public class FreeMarkerTemplateUtil {

    private FreeMarkerTemplateUtil() {
    }

    /** classpath 模板配置（/templates 目录），static 期设置 loader 一次 */
    private static final Configuration CLASSPATH_CONFIGURATION = new Configuration(Configuration.VERSION_2_3_22);

    /** 目录模板配置缓存，key = 目录路径，各目录相互隔离 */
    private static final ConcurrentMap<String, Configuration> DIR_CONFIGURATIONS = new ConcurrentHashMap<>();

    static {
        CLASSPATH_CONFIGURATION.setTemplateLoader(new ClassTemplateLoader(FreeMarkerTemplateUtil.class, "/templates"));
        CLASSPATH_CONFIGURATION.setDefaultEncoding("UTF-8");
        CLASSPATH_CONFIGURATION.setTemplateExceptionHandler(TemplateExceptionHandler.RETHROW_HANDLER);
    }

    public static Template getTemplate(String templateName) {
        try {
            return CLASSPATH_CONFIGURATION.getTemplate(templateName);
        } catch (IOException e) {
            throw SystemException.of(e.getMessage());
        }
    }

    /**
     * 自定义路径模板，各目录独立 Configuration，不劫持 classpath 加载
     *
     * @param templateName 模板名
     * @param templatesDir 模板目录
     * @return 模板
     */
    public static Template getTemplate(String templateName, String templatesDir) {
        if (StringUtils.isBlank(templatesDir)) {
            return getTemplate(templateName);
        }
        Configuration configuration = DIR_CONFIGURATIONS.computeIfAbsent(templatesDir, dir -> {
            Configuration config = new Configuration(Configuration.VERSION_2_3_22);
            try {
                config.setDirectoryForTemplateLoading(new File(dir));
            } catch (IOException e) {
                throw SystemException.of(e.getMessage(), e);
            }
            config.setDefaultEncoding("UTF-8");
            config.setTemplateExceptionHandler(TemplateExceptionHandler.RETHROW_HANDLER);
            return config;
        });
        try {
            return configuration.getTemplate(templateName);
        } catch (IOException e) {
            throw SystemException.of(e.getMessage());
        }
    }

    public static void clearCache() {
        CLASSPATH_CONFIGURATION.clearTemplateCache();
        DIR_CONFIGURATIONS.values().forEach(Configuration::clearTemplateCache);
    }


    public static String parseString(String content, Map<String, Object> params) throws IOException, TemplateException {
        Configuration stringConfig = new Configuration(Configuration.VERSION_2_3_22);
        StringTemplateLoader stringLoader = new StringTemplateLoader();
        stringLoader.putTemplate("_template_", content);
        stringConfig.setTemplateLoader(stringLoader);
        stringConfig.setDefaultEncoding("UTF-8");
        Template tpl = stringConfig.getTemplate("_template_", "utf-8");
        return FreeMarkerTemplateUtils.processTemplateIntoString(tpl, params);
    }
}
