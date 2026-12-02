/*
 * Copyright © 2015 The Gravitee team (http://gravitee.io)
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package io.gravitee.gateway.reactive.http.vertx;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;

import io.gravitee.common.http.IdGenerator;
import io.gravitee.gateway.api.buffer.Buffer;
import io.gravitee.gateway.reactive.api.context.GenericExecutionContext;
import io.gravitee.reporter.api.v4.metric.Metrics;
import io.netty.handler.codec.http2.Http2Error;
import io.netty.util.AttributeKey;
import io.reactivex.rxjava3.core.Flowable;
import io.reactivex.rxjava3.functions.Predicate;
import io.reactivex.rxjava3.observers.TestObserver;
import io.vertx.core.http.HttpClientOptions;
import io.vertx.core.http.HttpClosedException;
import io.vertx.core.http.HttpServerOptions;
import io.vertx.core.http.HttpVersion;
import io.vertx.core.http.StreamResetException;
import io.vertx.core.http.impl.HttpServerConnection;
import io.vertx.rxjava3.core.Vertx;
import io.vertx.rxjava3.core.http.HttpClient;
import io.vertx.rxjava3.core.http.HttpServer;
import java.io.IOException;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayNameGeneration;
import org.junit.jupiter.api.DisplayNameGenerator;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.slf4j.helpers.NOPLogger;

@DisplayNameGeneration(DisplayNameGenerator.ReplaceUnderscores.class)
class VertxHttpServerResponseBodyFailureTest {

    private static final int ANNOUNCED_BODY_LENGTH = 10_000;
    private static final int WRITTEN_BODY_LENGTH = 1_000;

    private Vertx vertx;
    private HttpServer server;
    private HttpClient client;

    @BeforeEach
    void startServerFailingMidBody() {
        vertx = Vertx.vertx();
        final GenericExecutionContext ctx = mock(GenericExecutionContext.class);
        lenient().when(ctx.metrics()).thenReturn(mock(Metrics.class));
        lenient().when(ctx.withLogger(any())).thenReturn(NOPLogger.NOP_LOGGER);
        final IdGenerator idGenerator = mock(IdGenerator.class);

        server = vertx
            .createHttpServer(new HttpServerOptions().setPort(0))
            .connectionHandler(connection ->
                ((HttpServerConnection) connection.getDelegate()).channelHandlerContext()
                    .channel()
                    .attr(AttributeKey.valueOf(VertxHttpServerRequest.NETTY_ATTR_CONNECTION_TIME))
                    .set(System.currentTimeMillis())
            )
            .requestHandler(nativeRequest -> {
                final VertxHttpServerResponse response = new VertxHttpServerResponse(
                    new VertxHttpServerRequest(nativeRequest, idGenerator)
                );
                response.headers().set("Content-Length", String.valueOf(ANNOUNCED_BODY_LENGTH));
                response.chunks(
                    Flowable.<Buffer>just(Buffer.buffer(new byte[WRITTEN_BODY_LENGTH])).concatWith(
                        Flowable.error(new IOException("The endpoint closed the connection mid-body"))
                    )
                );
                response.end(ctx).subscribe();
            })
            .listen()
            .blockingGet();
    }

    @AfterEach
    void stop() {
        if (client != null) {
            client.close().blockingAwait();
        }
        server.close().blockingAwait();
        vertx.close().blockingAwait();
    }

    @ParameterizedTest
    @EnumSource(value = HttpVersion.class, names = { "HTTP_1_1", "HTTP_2" })
    void should_fail_the_client_response_when_the_body_stream_fails_before_the_announced_length_is_written(HttpVersion version)
        throws InterruptedException {
        final var body = requestBodyOver(version);

        assertThat(body.await(5, TimeUnit.SECONDS)).as("the client is not left waiting for the missing bytes").isTrue();
        body.assertError(expectedClientErrorOver(version));
    }

    private Predicate<Throwable> expectedClientErrorOver(HttpVersion version) {
        return switch (version) {
            case HTTP_1_1 -> HttpClosedException.class::isInstance;
            case HTTP_2 -> error -> error instanceof StreamResetException reset && reset.getCode() == Http2Error.INTERNAL_ERROR.code();
            default -> throw new IllegalArgumentException("Unsupported HTTP version " + version);
        };
    }

    private TestObserver<io.vertx.core.buffer.Buffer> requestBodyOver(HttpVersion version) {
        client = vertx.createHttpClient(new HttpClientOptions().setProtocolVersion(version));

        return client
            .rxRequest(io.vertx.core.http.HttpMethod.GET, server.actualPort(), "localhost", "/")
            .flatMap(request -> request.rxSend())
            .flatMap(response -> response.rxBody())
            .test();
    }
}
