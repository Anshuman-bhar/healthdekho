package com.healthdekho.core;

import static com.healthdekho.core.Contracts.*;
import static com.healthdekho.core.Rules.*;
import java.time.*;
import java.util.*;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional
class PolicyService {
    private final CustomerRepository customers;
    private final ProductRepository products;
    private final CustomerPolicyRepository policies;
    private final InstallmentRepository installments;
    private final LedgerService ledger;
    private final RecommendationSelection selections;
    private final Clock clock;
    PolicyService(CustomerRepository customers,ProductRepository products,CustomerPolicyRepository policies,
                  InstallmentRepository installments,LedgerService ledger,RecommendationSelection selections,Clock clock) {
        this.customers=customers; this.products=products; this.policies=policies; this.installments=installments;
        this.ledger=ledger; this.selections=selections; this.clock=clock;
    }
    private Customer synchronize(long owner,LocalDate today) {
        Customer c=customers.lockActive(owner).orElseThrow(Rules::missing);
        policies.matureElapsed(owner,today);
        return c;
    }
    public List<ProductView> catalog(long owner) {
        synchronize(owner,LocalDate.now(clock));
        return products.findAvailableFor(owner).stream().map(p->new ProductView(p.id,p.code,p.name,p.type,p.termMonths,
            p.frequency,money(p.premium),money(p.sumInsured))).toList();
    }
    public List<Summary> list(long owner) {
        var today=LocalDate.now(clock);
        var c=synchronize(owner,today);
        return ledger.summaries(c,policies.findByCustomerIdOrderByNumber(owner),today);
    }
    public Summary detail(long owner,String number) {
        var today=LocalDate.now(clock);
        var c=synchronize(owner,today);
        return ledger.summaries(c,List.of(policies.requireOwned(owner,number)),today).getFirst();
    }
    private record Offer(Customer customer,Product product,Preview terms) {}
    private Offer offer(long owner,Registration r,LocalDate today) {
        var c=synchronize(owner,today);
        var product=products.findForRegistration(r.productId()).filter(p->p.active).orElseThrow(Rules::missing);
        if(policies.existsByCustomerIdAndProductIdAndCoverageStatus(owner,product.id,"ACTIVE"))
            throw conflict("An active policy already exists for this product");
        if(r.recommendationItemId()!=null) selections.verify(owner,product.id,r.recommendationItemId());
        return new Offer(c,product,Rules.preview(product,c.getDob(),r.startDate(),today));
    }
    public Preview preview(long owner,Registration r) { return offer(owner,r,LocalDate.now(clock)).terms(); }
    public Summary register(long owner,Registration r) {
        var today=LocalDate.now(clock);
        var offer=offer(owner,r,today);
        var p=policies.save(new CustomerPolicy(owner,offer.product(),"HDP-"+today.getYear()+"-"+UUID.randomUUID(),
            r.startDate(),offer.terms().maturityDate(),today));
        int step=interval(p.frequency);
        var rows=new ArrayList<Installment>();
        for(int i=0;i<offer.terms().installmentCount();i++) {
            rows.add(new Installment(p.id,i+1,due(r.startDate(),i,step),p.premium));
        }
        installments.saveAll(rows);
        if(r.recommendationItemId()!=null) selections.select(owner,p.productId,r.recommendationItemId());
        return ledger.summary(offer.customer(),p,rows,today);
    }
    public PageResult search(long owner,String number,String name,LocalDate dob,int page,int size) {
        number=clean(number); name=clean(name);
        if((number==null)==(name==null) || (name!=null && dob!=null))
            throw bad("Search by number, name, or number and date of birth");
        if(page<0 || size<1 || size>100 || (long)page*size>Integer.MAX_VALUE) throw bad("Invalid pagination");
        var today=LocalDate.now(clock);
        var c=synchronize(owner,today);
        var paging=PageRequest.of(page,size);
        var found = name!=null ? policies.searchByName(owner,name,paging)
            : dob!=null ? policies.searchByNumberAndDob(owner,number,dob,paging)
            : policies.searchByNumber(owner,number,paging);
        return new PageResult(ledger.summaries(c,found.getContent(),today),page,size,found.getTotalElements(),found.getTotalPages());
    }
    private String clean(String s) {
        if(s==null) return null;
        if(s.isBlank() || s.length()>200) throw bad("Search criteria must be nonblank and at most 200 characters");
        return s.trim();
    }
}
