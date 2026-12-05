package com.pfos.common;

import com.pfos.common.id.PrefixUlid;
import com.pfos.common.masking.SensitiveDataMaker;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.List;

public class Test {
    static void main() {
        System.out.println("=== 1. Generating Entity IDs ===");
        String paymentId = PrefixUlid.generate("pay");
        String orderId = PrefixUlid.generate("ord");
        String customerId = PrefixUlid.generate("cust");

        System.out.println("Payment ID : " + paymentId);
        System.out.println("Order ID   : " + orderId);
        System.out.println("Customer ID: " + customerId);
        System.out.println("\n=== 2. Monotonic Sorting (Same-Millisecond Ordering) ===");
        List<String> batchIds = new ArrayList<>();

        for(int i=0;i<5;i++){
            batchIds.add(PrefixUlid.generate("tx"));
        }

        System.out.println("Batch IDs: " + batchIds);

        List<String> suffled = new ArrayList<>(batchIds);
        Collections.shuffle(suffled);
        Collections.sort(suffled);
        System.out.println("Suffled sorted Batch IDs: " + suffled);
        System.out.println("Exact order preserved? "+ batchIds.equals(suffled));

        String parsed = PrefixUlid.parse("ord", customerId);
        System.out.println("Parsed Customer ID: " + parsed);




    }
}
