package org.batfish.vendor.arista.representation;

import com.google.common.collect.ImmutableList;
import com.google.common.collect.Range;
import org.batfish.common.Warnings;
import org.batfish.datamodel.Configuration;
import org.batfish.datamodel.routing_policy.as_path.AsSetsMatchingRanges;
import org.batfish.datamodel.routing_policy.as_path.InputAsPath;
import org.batfish.datamodel.routing_policy.as_path.MatchAsPath;
import org.batfish.datamodel.routing_policy.expr.BooleanExpr;

/** Matches routes whose AS path contains the specified ASN. EOS {@code match as <number>}. */
public class RouteMapMatchAsLine extends RouteMapMatchLine {

  private final long _asn;

  public RouteMapMatchAsLine(long asn) {
    _asn = asn;
  }

  public long getAsn() {
    return _asn;
  }

  @Override
  public BooleanExpr toBooleanExpr(Configuration c, AristaConfiguration cc, Warnings w) {
    return MatchAsPath.of(
        InputAsPath.instance(),
        AsSetsMatchingRanges.of(false, false, ImmutableList.of(Range.singleton(_asn))));
  }
}
