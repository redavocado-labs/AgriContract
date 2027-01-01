package com.agricontract.contract.infrastructure.feign;

import com.agricontract.contract.application.dto.ContractReadViews.CounterpartyContact;
import com.agricontract.contract.application.exception.UserServiceUnavailableException;
import feign.FeignException;
import feign.RetryableException;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class CounterpartyContactAdapterTest {
    private final UserServiceClient client = mock(UserServiceClient.class);
    private final CounterpartyContactAdapter adapter = new CounterpartyContactAdapter(client);

    @Test
    void thePhoneIsTheUsers_theAddressTheOrganizations() {
        when(client.getContactInfo("u-1")).thenReturn(new UserContactInfo("HTX", "0901234567"));
        when(client.getOrganizationMembership("u-1")).thenReturn(new OrganizationMembershipInfo("o-1"));
        when(client.getOrganizationPartyDetails("o-1")).thenReturn(new OrganizationPartyDetails("12 Lê Lợi"));

        CounterpartyContact found = adapter.find("u-1");

        assertThat(found).isEqualTo(new CounterpartyContact("HTX", "0901234567", "12 Lê Lợi"));
        assertThat(found.toString()).doesNotContain("0901234567").doesNotContain("Lê Lợi");
    }

    @Test
    void whatUserServiceDoesNotHave_isNull() {
        when(client.getContactInfo("u-1")).thenReturn(new UserContactInfo("HTX", null));
        when(client.getOrganizationMembership("u-1")).thenThrow(mock(FeignException.NotFound.class));
        assertThat(adapter.find("u-1")).isEqualTo(new CounterpartyContact("HTX", null, null));

        when(client.getContactInfo("u-2")).thenThrow(mock(FeignException.NotFound.class));
        when(client.getOrganizationMembership("u-2")).thenReturn(new OrganizationMembershipInfo("o-2"));
        when(client.getOrganizationPartyDetails("o-2")).thenThrow(mock(FeignException.NotFound.class));
        assertThat(adapter.find("u-2")).isEqualTo(new CounterpartyContact(null, null, null));
    }

    @Test
    void anyOtherFailure_isUnavailable_neverAHalfAnswer() {
        when(client.getContactInfo("u-1")).thenReturn(new UserContactInfo("HTX", "0901234567"));
        when(client.getOrganizationMembership("u-1")).thenThrow(mock(RetryableException.class));

        assertThatThrownBy(() -> adapter.find("u-1")).isInstanceOf(UserServiceUnavailableException.class);
    }
}
