package com.nexuspay.common.http;

import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.web.HttpMediaTypeNotAcceptableException;
import org.springframework.web.accept.HeaderContentNegotiationStrategy;
import org.springframework.web.context.request.NativeWebRequest;
import org.springframework.web.context.request.ServletWebRequest;
import org.springframework.web.servlet.config.annotation.ContentNegotiationConfigurer;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

import java.nio.charset.StandardCharsets;
import java.util.List;

@Configuration(proxyBeanMethods = false)
class JsonResponseConfiguration implements WebMvcConfigurer {

    private static final List<MediaType> JSON = List.of(MediaType.APPLICATION_JSON);
    private final HeaderContentNegotiationStrategy accept = new HeaderContentNegotiationStrategy();

    @Override
    public void configureContentNegotiation(ContentNegotiationConfigurer configurer) {
        configurer.strategies(List.of(this::resolveMediaTypes));
    }

    private List<MediaType> resolveMediaTypes(NativeWebRequest request) throws HttpMediaTypeNotAcceptableException {
        List<MediaType> ranges = accept.resolveMediaTypes(request);
        if (!(request instanceof ServletWebRequest servlet) || !HttpMethod.POST.equals(servlet.getHttpMethod())) {
            return ranges;
        }

        // Los POST de MVC producen JSON UTF-8. La misma selección se aplica a sus errores.
        MediaType match = null;
        for (MediaType range : ranges) {
            if (!range.includes(MediaType.APPLICATION_JSON) || !acceptsUtf8(range)) {
                continue;
            }
            // Un q=0 específico excluye JSON aunque un comodín tenga mayor calidad.
            if (match == null || range.removeQualityValue().isMoreSpecific(match.removeQualityValue())) {
                match = range;
            }
        }
        if (match == null || match.getQualityValue() == 0) {
            throw new HttpMediaTypeNotAcceptableException(JSON);
        }
        return JSON;
    }

    private boolean acceptsUtf8(MediaType range) {
        return range.getCharset() == null || StandardCharsets.UTF_8.equals(range.getCharset());
    }
}
