package org.batfish.vendor.arista.representation;

import com.google.common.collect.ImmutableList;
import java.util.List;
import javax.annotation.Nonnull;
import javax.annotation.ParametersAreNonnullByDefault;
import org.batfish.common.Warnings;
import org.batfish.datamodel.Configuration;
import org.batfish.datamodel.bgp.community.ExtendedCommunity;
import org.batfish.datamodel.routing_policy.communities.AllExtendedCommunities;
import org.batfish.datamodel.routing_policy.communities.CommunityIn;
import org.batfish.datamodel.routing_policy.communities.CommunitySet;
import org.batfish.datamodel.routing_policy.communities.CommunitySetDifference;
import org.batfish.datamodel.routing_policy.communities.CommunitySetExpr;
import org.batfish.datamodel.routing_policy.communities.CommunitySetUnion;
import org.batfish.datamodel.routing_policy.communities.InputCommunities;
import org.batfish.datamodel.routing_policy.communities.LiteralCommunitySet;
import org.batfish.datamodel.routing_policy.communities.SetCommunities;
import org.batfish.datamodel.routing_policy.statement.Statement;

/**
 * A route-map {@code set extcommunity rt <rt>+ [additive|delete]} line.
 *
 * <p>On EOS, without {@code additive} or {@code delete} the line replaces <em>all</em> extended
 * communities of the route (not only route-targets); standard communities are kept.
 */
@ParametersAreNonnullByDefault
public final class RouteMapSetExtcommunityRt extends RouteMapSetLine {

  public enum Mode {
    SET,
    ADDITIVE,
    DELETE
  }

  public RouteMapSetExtcommunityRt(Iterable<ExtendedCommunity> communities, Mode mode) {
    _communities = ImmutableList.copyOf(communities);
    _mode = mode;
  }

  @Override
  public void applyTo(
      List<Statement> statements, AristaConfiguration cc, Configuration c, Warnings w) {
    // Set lines read the input route's communities, so a second SetCommunities in the entry would
    // undo an earlier one (e.g. set community). Apply this line on top of that one instead.
    CommunitySetExpr input = InputCommunities.instance();
    if (!statements.isEmpty() && statements.get(statements.size() - 1) instanceof SetCommunities) {
      input = ((SetCommunities) statements.remove(statements.size() - 1)).getCommunitySetExpr();
    }
    LiteralCommunitySet literal = new LiteralCommunitySet(CommunitySet.of(_communities));
    CommunitySetExpr result =
        switch (_mode) {
          case SET ->
              CommunitySetUnion.of(
                  new CommunitySetDifference(input, AllExtendedCommunities.instance()), literal);
          case ADDITIVE -> CommunitySetUnion.of(input, literal);
          case DELETE -> new CommunitySetDifference(input, new CommunityIn(literal));
        };
    statements.add(new SetCommunities(result));
  }

  public @Nonnull List<ExtendedCommunity> getCommunities() {
    return _communities;
  }

  public @Nonnull Mode getMode() {
    return _mode;
  }

  private final @Nonnull List<ExtendedCommunity> _communities;
  private final @Nonnull Mode _mode;
}
