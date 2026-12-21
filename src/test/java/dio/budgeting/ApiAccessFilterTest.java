package dio.budgeting;

import dio.budgeting.infrastructure.http.ApiAccessFilter;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import static org.assertj.core.api.Assertions.assertThat;

class ApiAccessFilterTest {
    @Test
    void missingConfigurationFailsClosed() throws Exception {
        var request = new MockHttpServletRequest("GET", "/transactions/GROCERIES");
        var response = new MockHttpServletResponse();
        var chain = new MockFilterChain();

        new ApiAccessFilter("").doFilter(request, response, chain);

        assertThat(response.getStatus()).isEqualTo(503);
        assertThat(chain.getRequest()).isNull();
    }

    @Test
    void weakConfigurationFailsClosedEvenWhenPresented() throws Exception {
        var request = new MockHttpServletRequest("GET", "/transactions/GROCERIES");
        request.addHeader("X-API-Token", "short");
        var response = new MockHttpServletResponse();
        var chain = new MockFilterChain();

        new ApiAccessFilter("short").doFilter(request, response, chain);

        assertThat(response.getStatus()).isEqualTo(503);
        assertThat(chain.getRequest()).isNull();
    }

    @Test
    void authorizedRequestReachesApplication() throws Exception {
        var token = "fictional-local-regression-token-1234567890";
        var request = new MockHttpServletRequest("GET", "/transactions/GROCERIES");
        request.addHeader("X-API-Token", token);
        var response = new MockHttpServletResponse();
        var chain = new MockFilterChain();

        new ApiAccessFilter(token).doFilter(request, response, chain);

        assertThat(chain.getRequest()).isSameAs(request);
        assertThat(response.getStatus()).isEqualTo(200);
    }
}
