package com.healthdekho.core;

import static com.healthdekho.core.Contracts.*;
import static com.healthdekho.core.Rules.*;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.time.*;
import java.util.*;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional
class LedgerService {
    private final CustomerPolicyRepository policies;
    private final InstallmentRepository installments;
    private final PaymentRepository payments;
    private final CustomerRepository customers;
    private final Clock clock;
    LedgerService(CustomerPolicyRepository policies,InstallmentRepository installments,PaymentRepository payments,
                  CustomerRepository customers,Clock clock) {
        this.policies=policies; this.installments=installments; this.payments=payments; this.customers=customers; this.clock=clock;
    }

    List<Summary> summaries(Customer customer,List<CustomerPolicy> owned,LocalDate today) {
        var byPolicy=owned.isEmpty() ? Map.<Long,List<Installment>>of()
            : installments.findByPolicyIdInOrderByPolicyIdAscSequenceAsc(owned.stream().map(p->p.id).toList()).stream()
                .collect(Collectors.groupingBy(i->i.policyId));
        return owned.stream().map(p->summary(customer,p,byPolicy.get(p.id),today)).toList();
    }
    Summary summary(Customer c,CustomerPolicy p,List<Installment> rows,LocalDate today) {
        BigDecimal base=ZERO, paid=ZERO, fee=ZERO, feePaid=ZERO;
        boolean overdue=false;
        for(Installment i:rows) {
            i.assess(today);
            base=base.add(i.premium); paid=paid.add(i.principalPaid);
            fee=fee.add(i.penaltyRemaining()); feePaid=feePaid.add(i.penaltyPaid);
            overdue |= i.overdue(today);
        }
        var remaining=base.subtract(paid);
        var outstanding=remaining.add(fee);
        return new Summary(p.number,c.getName(),c.getDob(),p.productId,p.code,p.name,p.type,p.termMonths,
            p.frequency,money(p.premium),money(p.sumInsured),p.startDate,p.maturityDate,p.coverageStatus,
            status(outstanding,overdue,paid.add(feePaid)),money(base),money(paid),money(remaining),money(fee),money(outstanding));
    }
    public List<InstallmentView> schedule(long owner,String number) {
        customers.lockActive(owner).orElseThrow(Rules::missing);
        var p=policies.requireOwned(owner,number);
        var today=LocalDate.now(clock);
        return installments.findByPolicyIdInOrderByPolicyIdAscSequenceAsc(List.of(p.id)).stream().map(i->{
            i.assess(today);
            return new InstallmentView(i.id,i.sequence,i.dueDate,i.graceEnd,money(i.premium),money(i.principalPaid),
                money(i.principalRemaining()),money(i.penaltyAssessed),money(i.penaltyRemaining()),money(i.outstanding()),i.status(today));
        }).toList();
    }
    @Transactional(readOnly=true)
    public List<PaymentView> history(long owner,String number) {
        var p=policies.requireOwned(owner,number);
        return payments.findReceiptsByPolicy(owner,p.id).stream().map(r->view(r.payment(),r.sequence())).toList();
    }
    public List<PaymentView> post(long owner,String number,String key,PaymentBatch batch) {
        if(key==null || !key.matches("[A-Za-z0-9._:-]{1,128}")) throw bad("A valid Idempotency-Key is required");
        // Serializing by owner also prevents the same key racing on two different policies.
        customers.lockActive(owner).orElseThrow(Rules::missing);
        var policy=policies.requireOwned(owner,number);
        SortedMap<Long,BigDecimal> amounts=new TreeMap<>();
        for(var item:batch.items()) {
            if(amounts.putIfAbsent(item.installmentId(),item.amount())!=null) throw bad("Repeated installment ID");
        }
        String fingerprint=fingerprint(policy.id,batch.method(),amounts);
        var prior=payments.findReceiptsByKey(owner,key);
        if(!prior.isEmpty()) {
            if(!prior.getFirst().payment().fingerprint.equals(fingerprint)) throw conflict("Idempotency key already used for another payment");
            return prior.stream().map(r->view(r.payment(),r.sequence())).toList();
        }
        var rows=installments.lockByPolicyAndIds(policy.id,amounts.keySet());
        if(rows.size()!=amounts.size()) throw missing();
        var today=LocalDate.now(clock);
        var receipts=new ArrayList<PaymentView>();
        for(Installment row:rows) {
            row.assess(today);
            var amount=amounts.get(row.id);
            var fee=allocate(row,amount);
            var p=new Payment();
            p.customerId=owner; p.installmentId=row.id; p.reference="TXN-HD-"+UUID.randomUUID(); p.date=today;
            p.requestKey=key; p.fingerprint=fingerprint; p.method=batch.method(); p.principal=amount.subtract(fee); p.penalty=fee;
            payments.save(p);
            receipts.add(view(p,row.sequence));
        }
        return receipts;
    }
    static String fingerprint(long policy,Method method,SortedMap<Long,BigDecimal> amounts) {
        var canonical=new StringBuilder().append(policy).append('|').append(method);
        amounts.forEach((id,amount)->canonical.append('|').append(id).append(':').append(money(amount)));
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(canonical.toString().getBytes(StandardCharsets.UTF_8)));
        } catch(NoSuchAlgorithmException e) { throw new IllegalStateException(e); }
    }
    private PaymentView view(Payment p,int sequence) {
        return new PaymentView(p.reference,p.installmentId,sequence,p.date,p.method,money(p.principal.add(p.penalty)),money(p.principal),money(p.penalty));
    }
}
