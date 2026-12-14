package com.rased.screening.domain;

/**
 * The name matchers that make up a name score (ADR-0007). Every hit stores each matcher's score, so
 * an analyst or inspector can see why two names were judged alike (AC-US-09.1).
 */
public enum Matcher {
    /** 1 when both names have exactly the same name tokens (any order), otherwise 0. */
    EXACT_ALIAS,
    /** Share of identical tokens (Dice coefficient): "mohamed ben ali" vs "mohamed ali" = 0.8. */
    TOKEN_SET,
    /** Each token paired with its most similar token on the other side, averaged both ways. */
    JARO_WINKLER,
    /** Share of identical spelling keys: "Mohamed", "Muhammad" and the Arabic "mhmd" all agree. */
    PHONETIC
}
