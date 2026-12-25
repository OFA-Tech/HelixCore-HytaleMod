package net.ofatech.helixcore.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

class HelixCoreApiTest {

    @Test
    void beforeSetupGetThrowsAndFindIsEmpty() {
        HelixCoreApi.Holder.publish(null);

        assertThat(HelixCoreApi.find()).isEmpty();
        assertThatThrownBy(HelixCoreApi::get).isInstanceOf(IllegalStateException.class);
    }
}
