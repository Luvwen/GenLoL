package com.genlol.api.limites;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;

class IpClienteTest {

    @Test
    void ipv6SeAgrupaPorSlash64YIpv4QuedaIgual() {
        assertThat(IpCliente.clave("2001:db8:1:2:aaaa::1")).isEqualTo(IpCliente.clave("2001:db8:1:2:bbbb::9"))
                .isEqualTo("20010db800010002::/64");
        assertThat(IpCliente.clave("2001:db8:1:3::1")).isNotEqualTo(IpCliente.clave("2001:db8:1:2::1"));
        assertThat(IpCliente.clave("203.0.113.5")).isEqualTo("203.0.113.5");
    }

    private static MockHttpServletRequest pedido(String xff) {
        var pedido = new MockHttpServletRequest();
        pedido.setRemoteAddr("10.0.0.9");
        if (xff != null) {
            pedido.addHeader("X-Forwarded-For", xff);
        }
        return pedido;
    }

    @Test
    void sinProxiesConfiablesUsaLaIpDeLaConexionAunqueMandenXff() {
        assertThat(IpCliente.de(pedido("6.6.6.6"), 0)).isEqualTo("10.0.0.9");
    }

    @Test
    void conUnProxyTomaLaUltimaEntradaYNoLoQueAgregaElCliente() {
        assertThat(IpCliente.de(pedido("6.6.6.6, 203.0.113.7"), 1)).isEqualTo("203.0.113.7");
        assertThat(IpCliente.de(pedido("203.0.113.7"), 1)).isEqualTo("203.0.113.7");
        assertThat(IpCliente.de(pedido("2001:db8::1, 2001:db8::2"), 2)).isEqualTo("2001:db8::1");
    }

    @Test
    void cabeceraAusenteCortaOInvalidaVuelveALaConexion() {
        assertThat(IpCliente.de(pedido(null), 1)).isEqualTo("10.0.0.9");
        assertThat(IpCliente.de(pedido("203.0.113.7"), 2)).isEqualTo("10.0.0.9");
        assertThat(IpCliente.de(pedido("<script>"), 1)).isEqualTo("10.0.0.9");
    }
}
