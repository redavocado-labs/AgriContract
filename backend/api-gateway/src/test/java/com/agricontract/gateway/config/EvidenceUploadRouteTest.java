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
 * other route keeps the 1 MiB default.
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
                        "user-kyc-document-upload", "inspection-level2-manual-report-upload");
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
