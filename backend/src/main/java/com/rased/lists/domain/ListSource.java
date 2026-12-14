package com.rased.lists.domain;

/** The two official sanctions lists Rased downloads (ADR-0006). */
public enum ListSource {
    /** US Treasury OFAC Specially Designated Nationals list (SDN.XML). */
    OFAC_SDN,
    /** UN Security Council consolidated list (consolidated.xml). */
    UN_CONSOLIDATED
}
