package com.healthdekho.core;

/** The recommendation module verifies ownership; selection joins the policy creation transaction. */
public interface RecommendationSelection {
    void verify(long customerId, long productId, long itemId);
    void select(long customerId, long productId, long itemId);
}
