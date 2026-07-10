package com.voicethink.api.utils;

import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang.StringUtils;
import org.apache.http.conn.ssl.NoopHostnameVerifier;
import org.apache.http.conn.ssl.SSLConnectionSocketFactory;
import org.apache.http.conn.ssl.TrustStrategy;
import org.apache.http.impl.client.CloseableHttpClient;
import org.apache.http.impl.client.HttpClientBuilder;
import org.apache.http.impl.client.HttpClients;
import org.apache.http.ssl.SSLContexts;
import org.springframework.core.io.InputStreamResource;
import org.springframework.http.*;
import org.springframework.http.client.HttpComponentsClientHttpRequestFactory;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.RestTemplate;
import org.springframework.web.util.UriComponentsBuilder;

import javax.net.ssl.SSLContext;
import java.io.ByteArrayInputStream;
import java.net.URI;
import java.util.*;

@Slf4j
@Component
public class RestClient {
    private RestTemplate rest;
    private HttpHeaders headers;
    private HttpStatus status;

    // 在Java 17+中，无法修改HttpURLConnection的methods字段
    // 如果需要PATCH方法，请使用RestTemplate的exchange方法

    public RestClient() {
        this.rest = new RestTemplate();
        this.headers = new HttpHeaders();
        headers.add("Content-Type", "application/json");
        headers.add("Accept", "*/*");
    }

    public RestClient(int timeout, boolean verifySsl) {
        if (verifySsl) {
            SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
            factory.setReadTimeout(timeout);
            factory.setConnectTimeout(timeout);
            this.rest = new RestTemplate(factory);
        } else {
            try {
                TrustStrategy acceptingTrustStrategy = (chain, authType) -> true;
                SSLContext sslContext = SSLContexts.custom().loadTrustMaterial(null, acceptingTrustStrategy).build();
                SSLConnectionSocketFactory sslsf = new SSLConnectionSocketFactory(sslContext,
                        NoopHostnameVerifier.INSTANCE);

                HttpClientBuilder clientBuilder = HttpClients.custom();

                CloseableHttpClient httpClient = clientBuilder.setSSLSocketFactory(sslsf).build();

                HttpComponentsClientHttpRequestFactory requestFactory = new HttpComponentsClientHttpRequestFactory();
                requestFactory.setHttpClient(httpClient);
                requestFactory.setReadTimeout(timeout);
                requestFactory.setReadTimeout(timeout);
                this.rest = new RestTemplate(requestFactory);
            } catch (Throwable t) {
                log.error("error to init rest", t);
            }
        }
        this.headers = new HttpHeaders();
        headers.add("Content-Type", "application/json");
        headers.add("Accept", "*/*");
    }

    public String get(String url, Map<String, String> header) {
        HttpHeaders httpHeader = new HttpHeaders();
        for (Map.Entry<String, List<String>> entry : headers.entrySet()) {
            httpHeader.add(entry.getKey(), entry.getValue().get(0));
        }
        for (Map.Entry<String, String> entry : header.entrySet()) {
            httpHeader.add(entry.getKey(), entry.getValue());
        }
        HttpEntity<String> requestEntity = new HttpEntity<String>("", httpHeader);
        ResponseEntity<String> responseEntity = rest.exchange(url, HttpMethod.GET, requestEntity, String.class);
        this.setStatus(responseEntity.getStatusCode());
        return responseEntity.getBody();
    }

    public String get(String url) {
        HttpEntity<String> requestEntity = new HttpEntity<String>("", headers);
        ResponseEntity<String> responseEntity = rest.exchange(url, HttpMethod.GET, requestEntity, String.class);
        this.setStatus(responseEntity.getStatusCode());
        return responseEntity.getBody();
    }

    public String post(String url, String json) {
        HttpEntity<String> requestEntity = new HttpEntity<String>(json, headers);
        ResponseEntity<String> responseEntity = rest.exchange(url, HttpMethod.POST, requestEntity, String.class);
        this.setStatus(responseEntity.getStatusCode());
        return responseEntity.getBody();
    }

    public String post(String url, String json, Map<String, String> header) {
        HttpHeaders httpHeader = new HttpHeaders();
        for (Map.Entry<String, List<String>> entry : headers.entrySet()) {
            httpHeader.add(entry.getKey(), entry.getValue().get(0));
        }
        for (Map.Entry<String, String> entry : header.entrySet()) {
            httpHeader.add(entry.getKey(), entry.getValue());
        }
        HttpEntity<String> requestEntity = new HttpEntity<String>(json, httpHeader);
        ResponseEntity<String> responseEntity = rest.exchange(url, HttpMethod.POST, requestEntity, String.class);
        this.setStatus(responseEntity.getStatusCode());
        return responseEntity.getBody();
    }

    public HttpEntity<String> postForEntity(String url, String json, Map<String, String> header) {
        HttpHeaders httpHeader = new HttpHeaders();
        for (Map.Entry<String, List<String>> entry : headers.entrySet()) {
            httpHeader.add(entry.getKey(), entry.getValue().get(0));
        }
        for (Map.Entry<String, String> entry : header.entrySet()) {
            httpHeader.add(entry.getKey(), entry.getValue());
        }
        HttpEntity<String> requestEntity = new HttpEntity<String>(json, httpHeader);
        ResponseEntity<String> responseEntity = rest.exchange(url, HttpMethod.POST, requestEntity, String.class);
        return responseEntity;
    }

    public HttpEntity<String> patchForEntity(String url, String json, Map<String, String> header) {
        HttpHeaders httpHeader = new HttpHeaders();
        for (Map.Entry<String, List<String>> entry : headers.entrySet()) {
            httpHeader.add(entry.getKey(), entry.getValue().get(0));
        }
        for (Map.Entry<String, String> entry : header.entrySet()) {
            httpHeader.add(entry.getKey(), entry.getValue());
        }
        HttpEntity<String> requestEntity = new HttpEntity<String>(json, httpHeader);
        ResponseEntity<String> responseEntity = rest.exchange(url, HttpMethod.PATCH, requestEntity, String.class);
        return responseEntity;
    }

    public ResponseEntity<byte[]> forEntity(String method, String url, byte[] jsonBytes, Map<String, String> header) {
        HttpMethod httpMethod = HttpMethod.resolve(method);
        HttpHeaders httpHeader = new HttpHeaders();
        for (Map.Entry<String, List<String>> entry : headers.entrySet()) {
            httpHeader.add(entry.getKey(), entry.getValue().get(0));
        }
        for (Map.Entry<String, String> entry : header.entrySet()) {
            httpHeader.add(entry.getKey(), entry.getValue());
        }
        HttpEntity<byte[]> requestEntity = new HttpEntity<byte[]>(jsonBytes, httpHeader);
        ResponseEntity<byte[]> responseEntity = rest.exchange(url, httpMethod, requestEntity, byte[].class);
        return responseEntity;
    }

    public String put(String url, String json, Map<String, String> header) {
        HttpHeaders httpHeader = new HttpHeaders();
        for (Map.Entry<String, List<String>> entry : headers.entrySet()) {
            httpHeader.add(entry.getKey(), entry.getValue().get(0));
        }
        for (Map.Entry<String, String> entry : header.entrySet()) {
            httpHeader.add(entry.getKey(), entry.getValue());
        }
        HttpEntity<String> requestEntity = new HttpEntity<String>(json, httpHeader);
        ResponseEntity<String> responseEntity = rest.exchange(url, HttpMethod.PUT, requestEntity, String.class);
        this.setStatus(responseEntity.getStatusCode());
        return responseEntity.getBody();
    }

    public ResponseEntity<byte[]> getFile(String url, Map<String, String> header) {
        HttpHeaders httpHeader = new HttpHeaders();
        for (Map.Entry<String, List<String>> entry : headers.entrySet()) {
            httpHeader.add(entry.getKey(), entry.getValue().get(0));
        }
        if (header != null) {
            for (Map.Entry<String, String> entry : header.entrySet()) {
                if (entry.getValue() == null || entry.getValue().isEmpty() || entry.getValue().equals("null")) {
                    httpHeader.remove(entry.getKey());
                } else {
                    httpHeader.add(entry.getKey(), entry.getValue());
                }
            }
        }
        log.info("url:{}, header:{}", url, header);
        HttpEntity<String> requestEntity = new HttpEntity<String>("", httpHeader);
        UriComponentsBuilder uriComponentsBuilder = UriComponentsBuilder.fromHttpUrl(url);
        URI uri = uriComponentsBuilder.build(true).toUri();
        ResponseEntity<byte[]> responseEntity = rest.exchange(url, HttpMethod.GET, requestEntity, byte[].class);
        log.info("url:{}, header:{}, responseEntity:{}", url, header, responseEntity);
        return responseEntity;
    }

    public ResponseEntity<byte[]> getFileBindIp(String url, Map<String, String> header, Map<String, String> hostIpMap) {
        HttpHeaders httpHeader = new HttpHeaders();
        for (Map.Entry<String, List<String>> entry : headers.entrySet()) {
            httpHeader.add(entry.getKey(), entry.getValue().get(0));
        }
        if (header != null) {
            for (Map.Entry<String, String> entry : header.entrySet()) {
                if (entry.getValue() == null || entry.getValue().isEmpty() || entry.getValue().equals("null")) {
                    httpHeader.remove(entry.getKey());
                } else {
                    httpHeader.add(entry.getKey(), entry.getValue());
                }
            }
        }
        if (hostIpMap != null) {
            for (Map.Entry<String, String> entry : hostIpMap.entrySet()) {
                if (url.contains(entry.getKey())) {
                    url = StringUtils.replace(url, entry.getKey(), entry.getValue());
                    httpHeader.add("Host", entry.getKey());
                }
            }
        }
        log.info("url:{}, header:{}", url, header);
        HttpEntity<String> requestEntity = new HttpEntity<String>("", httpHeader);
        // UriComponentsBuilder uriComponentsBuilder =
        // UriComponentsBuilder.fromHttpUrl(url);
        // URI uri = uriComponentsBuilder.build(true).toUri();
        ResponseEntity<byte[]> responseEntity = rest.exchange(url, HttpMethod.GET, requestEntity, byte[].class);
        log.info("url:{}, header:{}, responseEntity:{}", url, header, responseEntity);
        return responseEntity;
    }

    public String postFile(String url, Map<String, String> header, Map<String, Object> formParam, String filename,
            String fileKey, byte[] fileValue) {
        HttpHeaders httpHeader = new HttpHeaders();
        for (Map.Entry<String, List<String>> entry : headers.entrySet()) {
            httpHeader.put(entry.getKey(), entry.getValue());
        }
        if (header != null) {
            for (Map.Entry<String, String> entry : header.entrySet()) {
                httpHeader.put(entry.getKey(), Arrays.asList(entry.getValue()));
            }
        }

        // 使用 LinkedMultiValueMap<String, Object> 但避免序列化问题
        MultiValueMap<String, Object> param = new LinkedMultiValueMap<>();

        // 创建文件资源
        InputStreamResource fileResource = new InputStreamResource(new ByteArrayInputStream(fileValue)) {
            @Override
            public String getFilename() {
                return filename;
            }

            @Override
            public long contentLength() {
                return fileValue.length;
            }
        };

        // 添加表单参数
        if (formParam != null) {
            for (Map.Entry<String, Object> entry : formParam.entrySet()) {
                param.add(entry.getKey(), entry.getValue());
            }
        }

        // 添加文件
        param.add(fileKey, fileResource);

        // 设置正确的Content-Type
        httpHeader.setContentType(MediaType.MULTIPART_FORM_DATA);

        HttpEntity<MultiValueMap<String, Object>> formEntity = new HttpEntity<>(param, httpHeader);

        ResponseEntity<String> responseEntity = rest.exchange(url, HttpMethod.POST, formEntity, String.class);
        this.setStatus(responseEntity.getStatusCode());
        return responseEntity.getBody();
    }

    public HttpStatus getStatus() {
        return status;
    }

    public void setStatus(HttpStatus status) {
        this.status = status;
    }
}
