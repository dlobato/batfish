package org.batfish.dataplane;

import static org.batfish.datamodel.Configuration.DEFAULT_VRF_NAME;
import static org.batfish.datamodel.matchers.AbstractRouteDecoratorMatchers.hasNextHop;
import static org.batfish.datamodel.matchers.AbstractRouteDecoratorMatchers.hasPrefix;
import static org.batfish.datamodel.matchers.BgpRouteMatchers.isEvpnType5RouteThat;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.allOf;
import static org.hamcrest.Matchers.hasItem;

import com.google.common.collect.ImmutableList;
import com.google.common.collect.ImmutableSet;
import com.google.common.collect.Table;
import java.io.IOException;
import java.util.Set;
import org.batfish.datamodel.AbstractRoute;
import org.batfish.datamodel.EvpnRoute;
import org.batfish.datamodel.Ip;
import org.batfish.datamodel.Prefix;
import org.batfish.datamodel.route.nh.NextHopVtep;
import org.batfish.dataplane.ibdp.IncrementalDataPlane;
import org.batfish.main.Batfish;
import org.batfish.main.BatfishTestUtils;
import org.batfish.main.TestrigText;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

/**
 * Multi-node Arista EVPN Type 5 test. Two leaves with EVPN over eBGP through one spine. Validates
 * that routes redistributed into BGP in TENANT-A on leaf1 appear in TENANT-A on leaf2 via EVPN Type
 * 5 route leaking.
 *
 * <pre>
 * Topology:
 *                    spine1 (AS 65000)
 *                   /                \
 *            Eth1  /                  \  Eth2
 *                 /                    \
 *   leaf1 (AS 65001)             leaf2 (AS 65002)
 *   VTEP: 192.168.254.3         VTEP: 192.168.254.4
 *   VRF TENANT-A:               VRF TENANT-A:
 *     Eth2: 10.1.10.1/24          Eth2: 10.2.10.1/24
 *     VNI 50101                   VNI 50101
 *     RT 50101:50101              RT 50101:50101
 * </pre>
 */
public class EvpnType5AristaMultinodeTest {
  private static final String TESTRIGS_PREFIX = "org/batfish/dataplane/testrigs/";
  private static final String TESTRIG_NAME = "evpn-type5-arista-multinode";
  private static final String VRF_NAME = "TENANT-A";
  private static final int VNI = 50101;

  @Rule public TemporaryFolder _folder = new TemporaryFolder();

  private Batfish getBatfish() throws IOException {
    Batfish batfish =
        BatfishTestUtils.getBatfishFromTestrigText(
            TestrigText.builder()
                .setConfigurationFiles(
                    TESTRIGS_PREFIX + TESTRIG_NAME, ImmutableList.of("spine1", "leaf1", "leaf2"))
                .setLayer1TopologyPrefix(TESTRIGS_PREFIX + TESTRIG_NAME)
                .build(),
            _folder);
    batfish.computeDataPlane(batfish.getSnapshot());
    return batfish;
  }

  @Test
  public void testEvpnType5RoutePropagation() throws IOException {
    Batfish batfish = getBatfish();
    IncrementalDataPlane dp = (IncrementalDataPlane) batfish.loadDataPlane(batfish.getSnapshot());

    Prefix leaf1Prefix = Prefix.strict("10.1.10.0/24");
    Prefix leaf2Prefix = Prefix.strict("10.2.10.0/24");
    Ip leaf1Vtep = Ip.parse("192.168.254.3");
    Ip leaf2Vtep = Ip.parse("192.168.254.4");

    // EVPN RIB: spine1 default VRF should have Type5 routes from both leaves
    Table<String, String, Set<EvpnRoute<?, ?>>> evpnRoutes = dp.getEvpnRoutes();
    Set<EvpnRoute<?, ?>> spine1Evpn = evpnRoutes.get("spine1", DEFAULT_VRF_NAME);
    assertThat(spine1Evpn, hasItem(isEvpnType5RouteThat(hasPrefix(leaf1Prefix))));
    assertThat(spine1Evpn, hasItem(isEvpnType5RouteThat(hasPrefix(leaf2Prefix))));

    // leaf1 default VRF should have leaf2's EVPN route (received from spine)
    Set<EvpnRoute<?, ?>> leaf1Evpn = evpnRoutes.get("leaf1", DEFAULT_VRF_NAME);
    assertThat(leaf1Evpn, hasItem(isEvpnType5RouteThat(hasPrefix(leaf2Prefix))));

    // leaf2 default VRF should have leaf1's EVPN route (received from spine)
    Set<EvpnRoute<?, ?>> leaf2Evpn = evpnRoutes.get("leaf2", DEFAULT_VRF_NAME);
    assertThat(leaf2Evpn, hasItem(isEvpnType5RouteThat(hasPrefix(leaf1Prefix))));

    // Main RIB: leaf1 TENANT-A should have leaf2's prefix via VTEP next hop
    Set<AbstractRoute> leaf1Routes = dp.getRibs().get("leaf1", VRF_NAME).getRoutes();
    assertThat(
        leaf1Routes,
        hasItem(allOf(hasPrefix(leaf2Prefix), hasNextHop(NextHopVtep.of(VNI, leaf2Vtep)))));

    // Main RIB: leaf2 TENANT-A should have leaf1's prefix via VTEP next hop
    Set<AbstractRoute> leaf2Routes = dp.getRibs().get("leaf2", VRF_NAME).getRoutes();
    assertThat(
        leaf2Routes,
        hasItem(allOf(hasPrefix(leaf1Prefix), hasNextHop(NextHopVtep.of(VNI, leaf1Vtep)))));
  }

  @Test
  public void testTraceroute() throws IOException {
    Batfish batfish = getBatfish();

    org.batfish.datamodel.Flow flow =
        org.batfish.datamodel.Flow.builder()
            .setIngressNode("leaf1")
            .setIngressVrf(VRF_NAME)
            .setSrcIp(Ip.parse("10.1.10.1"))
            .setDstIp(Ip.parse("10.2.10.1"))
            .build();

    java.util.SortedMap<
            org.batfish.datamodel.Flow, java.util.List<org.batfish.datamodel.flow.Trace>>
        traces =
            batfish
                .getTracerouteEngine(batfish.getSnapshot())
                .computeTraces(ImmutableSet.of(flow), false);

    assertThat(
        traces.get(flow),
        hasItem(
            org.batfish.datamodel.matchers.TraceMatchers.hasDisposition(
                org.batfish.datamodel.FlowDisposition.ACCEPTED)));
  }
}
