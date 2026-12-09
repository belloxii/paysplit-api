package com.paysplit.api.payments;

import jakarta.persistence.*;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "payment")
public class PaymentEntity {
    @Id private UUID id;
    @Column(name="user_id", nullable=false) private UUID userId;
    @Column(name="tx_ref", nullable=false, unique=true, length=160) private String txRef;
    @Column(name="amount_minor", nullable=false) private long amountMinor;
    @Column(nullable=false, length=3) private String currency;
    @Column(nullable=false, length=30) private String status;
    @Column(name="checkout_url", columnDefinition="text") private String checkoutUrl;
    @Column(name="provider_transaction_id", unique=true, length=80) private String providerTransactionId;
    @Column(name="created_at", nullable=false) private Instant createdAt;
    @Column(name="updated_at", nullable=false) private Instant updatedAt;
    protected PaymentEntity() {}
    public PaymentEntity(UUID userId, String txRef, long amountMinor, String currency) {
        this.id=UUID.randomUUID(); this.userId=userId; this.txRef=txRef;
        this.amountMinor=amountMinor; this.currency=currency; this.status="PENDING";
        this.createdAt=Instant.now(); this.updatedAt=this.createdAt;
    }
    public void setCheckoutUrl(String url) { this.checkoutUrl=url; this.updatedAt=Instant.now(); }
    public void markSuccessful(String transactionId) {
        if ("SUCCESSFUL".equals(status)) return;
        this.status="SUCCESSFUL"; this.providerTransactionId=transactionId; this.updatedAt=Instant.now();
    }
    public void markFailed() { if (!"SUCCESSFUL".equals(status)) { this.status="FAILED"; this.updatedAt=Instant.now(); } }
    public UUID getId(){return id;} public UUID getUserId(){return userId;}
    public String getTxRef(){return txRef;} public long getAmountMinor(){return amountMinor;}
    public String getCurrency(){return currency;} public String getStatus(){return status;}
    public String getCheckoutUrl(){return checkoutUrl;} public String getProviderTransactionId(){return providerTransactionId;}
}
