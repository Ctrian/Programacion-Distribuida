package com.programacion.distribuida.books;

import io.quarkus.runtime.ShutdownEvent;
import io.quarkus.runtime.StartupEvent;
import io.vertx.core.Vertx;
import io.vertx.ext.consul.CheckOptions;
import io.vertx.ext.consul.ConsulClient;
import io.vertx.ext.consul.ConsulClientOptions;
import io.vertx.ext.consul.ServiceOptions;
import jakarta.annotation.PostConstruct;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.event.Observes;
import jakarta.inject.Inject;
import org.eclipse.microprofile.config.inject.ConfigProperty;

import java.net.InetAddress;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

@ApplicationScoped
public class BooksLifeCycle {

    @Inject
    @ConfigProperty(name = "consul.host", defaultValue = "127.0.0.1")
    String consulHost;

    @Inject
    @ConfigProperty(name = "consul.port", defaultValue = "8500")
    Integer consulPort;

    @Inject
    @ConfigProperty(name = "quarkus.http.port", defaultValue = "8070")
    int appPort;

    @Inject
    @ConfigProperty(name = "app.name")
    String appName;

    private String serviceId;

    @PostConstruct
    public void construct() throws Exception {
        String ipAddress = InetAddress.getLocalHost().getHostName();
        serviceId = "%s %S : %d".formatted(appName, ipAddress, appPort);
    }

    void init(@Observes StartupEvent event, Vertx vertx) {
        if (appPort == 0) {
            System.err.println("Configura un puerto HTTP fijo para registrar app-authors en Consul");
            return;
        }

        try {
            ConsulClientOptions options = new ConsulClientOptions()
                    .setHost(consulHost)
                    .setPort(consulPort);

            ConsulClient client = ConsulClient.create(vertx, options);

            String ipAddress = InetAddress.getLocalHost().getHostName();

            this.serviceId = "%s-%s:%d".formatted(appName, ipAddress, appPort);

            var checkUrl = "http://%s:%d/ping".formatted(ipAddress, appPort);
            var checkOptions = new CheckOptions()
                    .setHttp(checkUrl)
                    .setInterval("10s")
                    .setDeregisterAfter("10s")
                    ;

            ServiceOptions serviceOptions = new ServiceOptions()
                    .setName(appName)
                    .setId(serviceId)
                    .setAddress(ipAddress)
                    .setPort(appPort)
                    .setCheckOptions(checkOptions);

            client.registerService(serviceOptions)
                    .onSuccess(it -> System.out.println("Service registered with consul: " + serviceId))
                    .onFailure(it -> System.out.println("Service registration failed: " + it.getMessage()));

        } catch (Exception e) {
            e.printStackTrace();
        }
    }

    public void destroy(@Observes ShutdownEvent event, Vertx vertx) {
        System.out.println("AuthorLifecycle.destroy() called");
        try {
            ConsulClientOptions options = new ConsulClientOptions()
                    .setHost(consulHost)
                    .setPort(consulPort);

            ConsulClient client = ConsulClient.create(vertx, options);

            client.deregisterService(serviceId)
                    .onSuccess(it -> System.out.println("Service deregistered from consul: " + serviceId))
                    .onFailure(it -> System.out.println("Service deregistration failed: " + it.getMessage()));

        } catch (Exception e) {
            e.printStackTrace();
        }
    }
}
