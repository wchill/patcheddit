/*
 * Copyright 2026 wchill.
 *
 * See the included NOTICE file for GPLv3 section 7 terms.
 */

package app.morphe.extension.baconreader.http;

import java.io.FilterInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.URI;

import app.morphe.extension.shared.requests.RedditNetworkThrottle;
import app.morphe.extension.shared.requests.RedditRouteResponseShim;
import org.apache.http.HttpClientConnection;
import org.apache.http.HttpEntity;
import org.apache.http.HttpException;
import org.apache.http.HttpHost;
import org.apache.http.HttpRequest;
import org.apache.http.HttpResponse;
import org.apache.http.conn.ClientConnectionManager;
import org.apache.http.entity.HttpEntityWrapper;
import org.apache.http.impl.client.DefaultHttpClient;
import org.apache.http.params.HttpParams;
import org.apache.http.protocol.ExecutionContext;
import org.apache.http.protocol.HttpContext;
import org.apache.http.protocol.HttpRequestExecutor;

@SuppressWarnings("deprecation")
public final class ThrottledApacheClient extends DefaultHttpClient {
    public ThrottledApacheClient(ClientConnectionManager manager, HttpParams params) {
        super(manager, params);
    }

    @Override protected HttpRequestExecutor createRequestExecutor() {
        return new HttpRequestExecutor() {
            @Override public HttpResponse execute(HttpRequest request, HttpClientConnection connection,
                                                  HttpContext context) throws IOException, HttpException {
                Object target = context.getAttribute(ExecutionContext.HTTP_TARGET_HOST);
                String host = target instanceof HttpHost ? ((HttpHost) target).getHostName()
                        : URI.create(request.getRequestLine().getUri()).getHost();
                if (!RedditRouteResponseShim.isRedditHost(host)) return super.execute(request, connection, context);

                RedditNetworkThrottle.Permit permit = RedditNetworkThrottle.acquire(host, () -> !connection.isOpen());
                boolean transferred = false;
                try {
                    HttpResponse response = super.execute(request, connection, context);
                    HttpEntity entity = response.getEntity();
                    if (entity == null || !entity.isStreaming() || entity.getContentLength() == 0) return response;
                    response.setEntity(track(entity, permit));
                    transferred = true;
                    return response;
                } finally {
                    if (!transferred) permit.close();
                }
            }
        };
    }

    private static HttpEntity track(HttpEntity entity, RedditNetworkThrottle.Permit permit) {
        return new HttpEntityWrapper(entity) {
            @Override public InputStream getContent() throws IOException {
                try {
                    return new FilterInputStream(super.getContent()) {
                        @Override public int read() throws IOException {
                            try {
                                int result = in.read();
                                if (result == -1) permit.close();
                                return result;
                            } catch (IOException failure) {
                                permit.close();
                                throw failure;
                            }
                        }

                        @Override public int read(byte[] bytes, int offset, int length) throws IOException {
                            try {
                                int result = in.read(bytes, offset, length);
                                if (result == -1) permit.close();
                                return result;
                            } catch (IOException failure) {
                                permit.close();
                                throw failure;
                            }
                        }

                        @Override public void close() throws IOException {
                            try {
                                super.close();
                            } finally {
                                permit.close();
                            }
                        }
                    };
                } catch (IOException | RuntimeException failure) {
                    permit.close();
                    throw failure;
                }
            }

            @Override public void writeTo(OutputStream output) throws IOException {
                try {
                    super.writeTo(output);
                } finally {
                    permit.close();
                }
            }

            @Override public void consumeContent() throws IOException {
                try {
                    super.consumeContent();
                } finally {
                    permit.close();
                }
            }
        };
    }
}
