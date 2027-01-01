package com.agricontract.gateway.config;

import static org.assertj.core.api.Assertions.assertThat;

import com.agricontract.gateway.filter.RequestBodyLimitGatewayFilterFactory;
import java.util.Comparator;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.cloud.gateway.route.Route;
import org.springframework.cloud.gateway.route.RouteLocator;
import org.springframework.http.HttpMethod;
import org.springframework.mock.http.server.reactive.MockServerHttpRequest;
import org.springframework.mock.web.server.MockServerWebExchange;
import reactor.core.publisher.Mono;

/**
 * The routes of application.yml (D71, #746, D104, #748): POST .../milestones/{mid}/evidence, inspection report files,
 * the two plot file uploads, the KYC document upload and the Level 2 manual report file (#987) lift the body cap to 10 MiB, the KML plot import and the plot update to 5 MiB; every
 * other route keeps the 1 MiB default. #838 adds the product image upload (5 MiB) and the public representative form.
 */
@SpringBootTest
class EvidenceUploadRouteTest {

    @Autowired
    RouteLocator routes;

    @Test
    void theEvidenceUpload_isTheOnlyRouteWithA10MiBCap() {
        Route upload = match(HttpMethod.POST, "/api/v1/contracts/c1/milestones/m1/evidence");
        assertThat(upload.getId()).isEqualTo("contract-milestone-evidence-upload");
        assertThat(upload.getUri().getPort()).isEqualTo(8083);
        assertThat(Long.parseLong(upload.getMetadata().get(RequestBodyLimitGatewayFilterFactory.ROUTE_LIMIT_METADATA)
                .toString())).isEqualTo(10_485_760L);

        for (Route other : new Route[] {
                match(HttpMethod.GET, "/api/v1/contracts/c1/milestones/m1/evidence"),
                match(HttpMethod.POST, "/api/v1/contracts/c1/milestones/m1/weigh"),
                match(HttpMethod.POST, "/api/v1/contracts")}) {
            assertThat(other.getId()).isEqualTo("contract-service");
        }
        assertThat(routes.getRoutes().filter(r -> r.getMetadata()
                        .containsKey(RequestBodyLimitGatewayFilterFactory.ROUTE_LIMIT_METADATA))
                .map(Route::getId).collectList().block())
                .containsExactlyInAnyOrder("contract-milestone-evidence-upload", "product-plot-kml-import",
                        "product-plot-kml-update", "product-plot-file-upload", "inspection-report-file-upload",
                        "user-kyc-document-upload", "inspection-level2-manual-report-upload",
                        "product-image-upload", "organization-representative-request", "account-recovery-request");
    }

    // UC10 / UC11 (D104): the two plot file uploads, and only those, get the 10 MiB cap on product-service
    @Test
    void thePlotFileUploads_getThe10MiBCap_theRestOfProductKeepsItsOwn() {
        for (String path : new String[] {"/api/v1/plots/p1/cadastral-extract", "/api/v1/plots/p1/field-photos"}) {
            Route upload = match(HttpMethod.POST, path);
            assertThat(upload.getId()).isEqualTo("product-plot-file-upload");
            assertThat(upload.getUri().getPort()).isEqualTo(8082);
            assertThat(limit(upload)).isEqualTo(10_485_760L);
        }
        for (Route other : new Route[] {
                match(HttpMethod.GET, "/api/v1/plots/p1/cadastral-extract"),
                match(HttpMethod.GET, "/api/v1/plots/p1/field-photos"),
                match(HttpMethod.POST, "/api/v1/plots/p1/other"),
                match(HttpMethod.GET, "/api/v1/plots")}) {
            assertThat(other.getId()).isEqualTo("product-service");
            assertThat(other.getMetadata())
                    .doesNotContainKey(RequestBodyLimitGatewayFilterFactory.ROUTE_LIMIT_METADATA);
        }
        // the KML import on the parent path keeps its 5 MiB
        assertThat(limit(match(HttpMethod.POST, "/api/v1/plots"))).isEqualTo(5_242_880L);
    }

    // #746: the KML plot import gets 5 MiB, the inspection report file upload 10 MiB; their GET siblings keep 1 MiB
    @Test
    void kmlImportAndInspectionReportFiles_getTheirOwnCaps() {
        Route kml = match(HttpMethod.POST, "/api/v1/plots");
        assertThat(kml.getId()).isEqualTo("product-plot-kml-import");
        assertThat(kml.getUri().getPort()).isEqualTo(8082);
        assertThat(limit(kml)).isEqualTo(5_242_880L);

        Route report = match(HttpMethod.POST, "/api/v1/inspections/c1/milestones/m1/report-files");
        assertThat(report.getId()).isEqualTo("inspection-report-file-upload");
        assertThat(report.getUri().getPort()).isEqualTo(8087);
        assertThat(limit(report)).isEqualTo(10_485_760L);

        assertThat(match(HttpMethod.GET, "/api/v1/plots").getId()).isEqualTo("product-service");
        assertThat(match(HttpMethod.POST, "/api/v1/plots/p1/other").getId()).isEqualTo("product-service");
        // #901: the import preview takes the same KML as the import
        assertThat(match(HttpMethod.POST, "/api/v1/plots/import-preview").getId()).isEqualTo("product-plot-kml-import");
        assertThat(limit(match(HttpMethod.POST, "/api/v1/plots/import-preview"))).isEqualTo(5_242_880L);
        assertThat(match(HttpMethod.POST, "/api/v1/inspections/c1/milestones/m1/reports").getId())
                .isEqualTo("inspection-service");
    }

    // #766 (D113): updatePlot with a KML gets the 5 MiB of the import; only POST /plots and PATCH /plots/{id} do
    @Test
    void plotUpdate_gets5MiB_onlyForPatchOfOnePlot() {
        Route update = match(HttpMethod.PATCH, "/api/v1/plots/p1");
        assertThat(update.getId()).isEqualTo("product-plot-kml-update");
        assertThat(update.getUri().getPort()).isEqualTo(8082);
        assertThat(limit(update)).isEqualTo(5_242_880L);
        assertThat(limit(match(HttpMethod.POST, "/api/v1/plots"))).isEqualTo(5_242_880L);

        for (Route other : new Route[] {
                match(HttpMethod.PATCH, "/api/v1/plots"),
                match(HttpMethod.POST, "/api/v1/plots/p1"),
                match(HttpMethod.DELETE, "/api/v1/plots/p1"),
                match(HttpMethod.GET, "/api/v1/plots/p1"),
                match(HttpMethod.PATCH, "/api/v1/plots/p1/other"),
                match(HttpMethod.PATCH, "/api/v1/listings/l1")}) {
            assertThat(other.getId()).isEqualTo("product-service");
            assertThat(other.getMetadata())
                    .doesNotContainKey(RequestBodyLimitGatewayFilterFactory.ROUTE_LIMIT_METADATA);
        }
    }

    // #748: the KYC document upload, and only it, gets the 10 MiB cap on user-service
    @Test
    void theKycDocumentUpload_gets10MiB_theRestOfUserKeepsTheDefault() {
        Route upload = match(HttpMethod.POST, "/api/v1/users/me/kyc-documents");
        assertThat(upload.getId()).isEqualTo("user-kyc-document-upload");
        assertThat(upload.getUri().getPort()).isEqualTo(8081);
        assertThat(limit(upload)).isEqualTo(10_485_760L);

        for (Route other : new Route[] {
                match(HttpMethod.GET, "/api/v1/users/me/kyc-documents"),
                match(HttpMethod.GET, "/api/v1/users/me/kyc-documents/d1"),
                match(HttpMethod.DELETE, "/api/v1/users/me/kyc-documents/d1"),
                match(HttpMethod.POST, "/api/v1/users/me/kyc/resubmit"),
                match(HttpMethod.POST, "/api/v1/users/register"),
                match(HttpMethod.GET, "/api/v1/admin/users/u1/kyc-documents/d1")}) {
            assertThat(other.getId()).isEqualTo("user-service");
            assertThat(other.getMetadata())
                    .doesNotContainKey(RequestBodyLimitGatewayFilterFactory.ROUTE_LIMIT_METADATA);
        }
    }

    // #987: the Level 2 manual report file, and only it, gets 10 MiB on the admin inspection paths
    @Test
    void theLevel2ManualReportUpload_gets10MiB_theRestOfAdminInspectionsKeepsTheDefault() {
        Route upload = match(HttpMethod.POST, "/api/v1/admin/inspections/level2/commissions/c1/manual-report-files");
        assertThat(upload.getId()).isEqualTo("inspection-level2-manual-report-upload");
        assertThat(upload.getUri().getPort()).isEqualTo(8087);
        assertThat(limit(upload)).isEqualTo(10_485_760L);
        assertThat(upload.getMetadata().get("response-timeout")).isNotNull();

        for (Route other : new Route[] {
                match(HttpMethod.GET, "/api/v1/admin/inspections/level2/commissions/c1/manual-report-files"),
                match(HttpMethod.POST, "/api/v1/admin/inspections/level2/commissions/c1/manual-report"),
                match(HttpMethod.POST, "/api/v1/admin/inspections/cases")}) {
            assertThat(other.getId()).isEqualTo("inspection-service");
            assertThat(other.getMetadata())
                    .doesNotContainKey(RequestBodyLimitGatewayFilterFactory.ROUTE_LIMIT_METADATA);
        }
    }

    // #838: product image upload 5 MiB; the public representative form carries a letter and an ID document
    @Test
    void productImageUploadAndRepresentativeForm_getTheirOwnCaps_theirSiblingsKeepTheDefault() {
        Route image = match(HttpMethod.POST, "/api/v1/product-images");
        assertThat(image.getId()).isEqualTo("product-image-upload");
        assertThat(image.getUri().getPort()).isEqualTo(8082);
        assertThat(limit(image)).isEqualTo(5_242_880L);

        Route form = match(HttpMethod.POST, "/api/v1/public/organizations/representative-requests");
        assertThat(form.getId()).isEqualTo("organization-representative-request");
        assertThat(form.getUri().getPort()).isEqualTo(8081);
        assertThat(limit(form)).isEqualTo(20_971_520L);

        Route imageRead = match(HttpMethod.GET, "/api/v1/product-images/i1");
        assertThat(imageRead.getId()).isEqualTo("product-image-download");
        assertThat(imageRead.getUri().getPort()).isEqualTo(8082);
        assertThat(imageRead.getMetadata()).doesNotContainKey(RequestBodyLimitGatewayFilterFactory.ROUTE_LIMIT_METADATA);
        // no public wildcard: other /api/v1/public/organizations paths have no route at all
        assertThat(match(HttpMethod.GET, "/api/v1/public/organizations/representative-requests")).isNull();
    }

    // #838: each new path reaches the service that owns it (gateway design 3, rows of 02/12/2026)
    @Test
    void phase2CollaborationPaths_reachTheirOwningService() {
        record Expected(HttpMethod method, String path, String routeId, int port) { }
        for (Expected e : new Expected[] {
                new Expected(HttpMethod.GET, "/api/v1/rfqs", "rfq-service", 8095),
                new Expected(HttpMethod.POST, "/api/v1/rfqs/r1/publish", "rfq-service", 8095),
                new Expected(HttpMethod.GET, "/api/v1/conversations", "conversation-service", 8094),
                new Expected(HttpMethod.POST, "/api/v1/conversations/c1/messages", "conversation-service", 8094),
                new Expected(HttpMethod.GET, "/api/v1/admin/conversations", "conversation-service", 8094),
                new Expected(HttpMethod.GET, "/api/v1/admin/conversations/c1/messages", "conversation-service", 8094),
                new Expected(HttpMethod.GET, "/ws/v1/conversations", "conversation-websocket", 8094),
                new Expected(HttpMethod.GET, "/api/v1/organizations/me", "user-service", 8081),
                new Expected(HttpMethod.POST, "/api/v1/organizations/applications", "user-service", 8081),
                new Expected(HttpMethod.GET, "/api/v1/admin/organizations/reviews", "user-service", 8081),
                new Expected(HttpMethod.GET, "/api/v1/admin/organizations/reviews/r1/documents/d1",
                        "organization-review-document", 8081),
                new Expected(HttpMethod.GET, "/api/v1/admin/account-recovery/requests/r1/documents/ID_DOCUMENT",
                        "account-recovery-document", 8081),
                new Expected(HttpMethod.GET, "/api/v1/admin/account-recovery/requests/r1", "user-service", 8081),
                new Expected(HttpMethod.GET, "/api/v1/product-images/i1", "product-image-download", 8082),
                new Expected(HttpMethod.GET, "/api/v1/admin/accounts", "user-service", 8081),
                new Expected(HttpMethod.GET, "/api/v1/admin/role-changes", "user-service", 8081),
                new Expected(HttpMethod.GET, "/api/v1/admin/kyc-reads", "user-service", 8081),
                new Expected(HttpMethod.GET, "/api/v1/consents", "user-service", 8081),
                new Expected(HttpMethod.GET, "/api/v1/consents/statements/TERMS_OF_USE", "user-service", 8081),
                new Expected(HttpMethod.GET, "/api/v1/eudr/evidence-packages", "audit-service", 8092),
                new Expected(HttpMethod.GET, "/api/v1/eudr/evidence-packages/p1/files/PDF",
                        "eudr-evidence-package-file", 8092),
                new Expected(HttpMethod.POST, "/api/v1/admin/eudr/evidence-packages/p1/regeneration",
                        "audit-service", 8092)}) {
            Route route = match(e.method(), e.path());
            assertThat(route).as(e.method() + " " + e.path()).isNotNull();
            assertThat(route.getId()).as(e.method() + " " + e.path()).isEqualTo(e.routeId());
            assertThat(route.getUri().getPort()).as(e.method() + " " + e.path()).isEqualTo(e.port());
        }
        assertThat(match(HttpMethod.GET, "/ws/v1/conversations").getUri().getScheme()).isEqualTo("ws");
        // downloads and the upload get the longer timeout of gateway design 5.1
        for (String id : new String[] {"eudr-evidence-package-file", "product-image-upload",
                "organization-representative-request", "organization-review-document", "product-image-download",
                "account-recovery-document"}) {
            assertThat(routes.getRoutes().filter(r -> r.getId().equals(id)).blockFirst().getMetadata())
                    .containsKey("response-timeout");
        }
    }

    // #993 (gateway design 5.1): file downloads get the download timeout and keep the default body cap
    @Test
    void fileDownloads_getTheDownloadTimeout() {
        for (String path : new String[] {"/api/v1/contracts/c1/documents/d1",
                "/api/v1/contracts/c1/milestones/m1/evidence/f1"}) {
            Route download = match(HttpMethod.GET, path);
            assertThat(download.getId()).as(path).isEqualTo("contract-file-download");
            assertThat(download.getUri().getPort()).isEqualTo(8083);
            assertThat(download.getMetadata().get("response-timeout")).isNotNull();
            assertThat(download.getMetadata())
                    .doesNotContainKey(RequestBodyLimitGatewayFilterFactory.ROUTE_LIMIT_METADATA);
        }
        Route report = match(HttpMethod.GET, "/api/v1/admin/inspections/level2/reports/r1/file");
        assertThat(report.getId()).isEqualTo("inspection-level2-report-download");
        assertThat(report.getUri().getPort()).isEqualTo(8087);
        assertThat(report.getMetadata().get("response-timeout")).isNotNull();

        // the lists and every other method stay on the service route with the JSON timeout
        for (Route other : new Route[] {
                match(HttpMethod.GET, "/api/v1/contracts/c1/documents"),
                match(HttpMethod.GET, "/api/v1/contracts/c1/milestones/m1/evidence"),
                match(HttpMethod.DELETE, "/api/v1/contracts/c1/documents/d1")}) {
            assertThat(other.getId()).isEqualTo("contract-service");
            assertThat(other.getMetadata()).doesNotContainKey("response-timeout");
        }
        assertThat(match(HttpMethod.GET, "/api/v1/admin/inspections/level2/reports/r1").getId())
                .isEqualTo("inspection-service");
    }

    private static long limit(Route route) {
        return Long.parseLong(route.getMetadata().get(RequestBodyLimitGatewayFilterFactory.ROUTE_LIMIT_METADATA)
                .toString());
    }

    private Route match(HttpMethod method, String path) {
        MockServerWebExchange exchange = MockServerWebExchange.from(MockServerHttpRequest.method(method, path).build());
        return routes.getRoutes()
                .sort(Comparator.comparingInt(Route::getOrder))
                .concatMap(route -> Mono.from(route.getPredicate().apply(exchange))
                        .filter(Boolean::booleanValue).map(matched -> route))
                .next()
                .block();
    }
}
