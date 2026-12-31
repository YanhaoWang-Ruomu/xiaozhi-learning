package com.ruomu.enterprisesupport.service;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.ruomu.enterprisesupport.config.*;
import com.ruomu.enterprisesupport.dto.KnowledgePreviewResponse;
import com.ruomu.enterprisesupport.dto.KnowledgeSearchResponse.Match;
import com.ruomu.enterprisesupport.eval.RetrievalEval;
import org.springframework.core.env.StandardEnvironment;
import java.nio.file.*;import java.nio.charset.StandardCharsets;import java.security.MessageDigest;import java.time.Instant;import java.util.*;

/** Paired ranking evaluation with shared RRF candidates and unchanged baseline eligibility. */
public final class DedicatedRerankEval {
    // Pin the reviewed inventory, then verify the actual classpath bytes before live evaluation.
    public static void verifyPayload(Path dataset, KnowledgePreviewResponse preview) throws Exception {
        var manifest = Files.readAllBytes(dataset.resolveSibling("dedicated-rerank-payload.json"));
        if (!sha256(manifest).equals("2e2304b3fc0f12e6c54df409d565d5667e2eb361fb9888f5108de529b97a5d1f")) {
            throw new IllegalArgumentException("Unreviewed rerank manifest");
        }
        var files = new ObjectMapper().readTree(manifest).required("files");
        String input = "evals/" + dataset.getFileName();
        if (!sha256(Files.readAllBytes(dataset)).equals(files.path(input).asText())) {
            throw new IllegalArgumentException("Unreviewed dataset");
        }
        var resources = new HashSet<String>();
        resources.add("knowledge/catalog.txt");
        preview.documents().forEach(d -> resources.add(d.source()));
        if (files.size() != resources.size() + 1) throw new IllegalArgumentException("Corpus inventory mismatch");
        for (String resource : resources) {
            String expected = files.path("backend/src/main/resources/" + resource).asText();
            try (var stream = DedicatedRerankEval.class.getResourceAsStream("/" + resource)) {
                if (stream == null || !sha256(stream.readAllBytes()).equals(expected)) {
                    throw new IllegalArgumentException("Unreviewed corpus: " + resource);
                }
            }
        }
    }
    private static String sha256(byte[] bytes) throws Exception {
        return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
    }
    public static void main(String[] args)throws Exception{
        if(args.length!=2)throw new IllegalArgumentException("dataset output");
        var json=new ObjectMapper();Path dataset=Path.of(args[0]),out=Path.of(args[1]);Files.createDirectory(out);
        var docs=new KnowledgeDocumentService();var corpus=docs.preview().chunks();
        verifyPayload(dataset, docs.preview());
        var cases=RetrievalEval.load(dataset,docs.preview());
        DashScopeNetworkConfig.dashScopeNetworkPolicy(new StandardEnvironment()).postProcessBeanFactory(null);
        var dense=new KnowledgeSearchService(docs,new KnowledgeEmbeddingConfig().knowledgeEmbeddingModel(),new PineconeClient(json,System.getenv("PINECONE_API_KEY"),System.getenv("PINECONE_INDEX_HOST")));
        var hybrid=new HybridKnowledgeService(docs,dense,new AiConfig().qwenChatModel(),"hybrid");
        String model=System.getenv().getOrDefault("ENTERPRISE_RERANK_MODEL","gte-rerank-v2");
        String endpoint=System.getenv().getOrDefault("ENTERPRISE_RERANK_ENDPOINT","https://dashscope.aliyuncs.com/api/v1/services/rerank/text-rerank/text-rerank");
        var reranker=new DedicatedReranker(model,endpoint);var rows=new ArrayList<Map<String,Object>>();
        for(var c:cases){
            var row=new LinkedHashMap<String,Object>();row.put("id",c.id());row.put("query",c.query());row.put("gold",c.evidence());long start=System.nanoTime();
            try{
                var base=hybrid.search(c.query());row.put("baselineMs",(System.nanoTime()-start)/1000000);row.put("baseline",base);
                var eligible=base.ranked().stream().filter(x->x.dense()>=.80||(x.bm25()>0&&x.relevance()>=.52)).map(HybridKnowledgeService.Candidate::index).collect(java.util.stream.Collectors.toSet());
                start=System.nanoTime();var ranking=reranker.rerank(c.query(),base.ranked());row.put("rerankMs",(System.nanoTime()-start)/1000000);
                var accepted=ranking.stream().filter(x->eligible.contains(x.index())).limit(2).map(x->new Match(x.index(),x.source(),x.relevance(),x.text())).toList();
                row.put("ranking",ranking);row.put("accepted",accepted);
                row.put("baselineRecall",CorrectiveRagEval.recall(c,base.accepted(),corpus));row.put("rerankRecall",CorrectiveRagEval.recall(c,accepted,corpus));
                row.put("baselineFalseAccept",c.evidence().isEmpty()&&!base.accepted().isEmpty());row.put("rerankFalseAccept",c.evidence().isEmpty()&&!accepted.isEmpty());row.put("status","OK");
            }catch(RuntimeException e){row.put("status","ERROR");row.put("errorType",e.getClass().getSimpleName());String message=e.getMessage();row.put("code",message!=null&&message.matches("RERANK_[A-Z0-9_]+")?message:"RERANK_OR_RETRIEVAL_UNAVAILABLE");}
            rows.add(row);Files.writeString(out.resolve("trials.jsonl"),json.writeValueAsString(row)+"\n",StandardCharsets.UTF_8,StandardOpenOption.CREATE,StandardOpenOption.APPEND);
            System.out.println("RERANK_EVAL "+c.id()+" "+row.get("status"));if("ERROR".equals(row.get("status")))break;
        }
        var positive=rows.stream().filter(r->!((List<?>)r.get("gold")).isEmpty()).toList();
        var summary=new LinkedHashMap<String,Object>();summary.put("at",Instant.now().toString());summary.put("model",model);summary.put("endpoint",endpoint);
        summary.put("datasetSha256",HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(Files.readAllBytes(dataset))));
        summary.put("planned",cases.size());summary.put("recorded",rows.size());summary.put("positiveCount",positive.size());
        for(String prefix:List.of("baseline","rerank")){
            summary.put(prefix+"Recall",positive.stream().mapToDouble(r->((Number)r.getOrDefault(prefix+"Recall",0)).doubleValue()).average().orElse(0));
            summary.put(prefix+"FalseAccepts",rows.stream().filter(r->Boolean.TRUE.equals(r.get(prefix+"FalseAccept"))).count());
        }
        long failures=rows.stream().filter(r->!"OK".equals(r.get("status"))).count();summary.put("failures",failures);
        summary.put("meanRerankMs",rows.stream().filter(r->r.containsKey("rerankMs")).mapToLong(r->((Number)r.get("rerankMs")).longValue()).average().orElse(0));
        boolean gate=CorrectiveRagEval.releaseGate(((Number)summary.get("baselineRecall")).doubleValue(),((Number)summary.get("rerankRecall")).doubleValue(),
            ((Number)summary.get("baselineFalseAccepts")).longValue(),((Number)summary.get("rerankFalseAccepts")).longValue(),failures,cases.size(),rows.size());
        summary.put("releaseGate",gate?"PASS_FIXED_SAMPLE_ONLY":"FAIL_DO_NOT_ENABLE_BY_DEFAULT");
        summary.put("limits","Read-only real Pinecone/dedicated model. Same candidates and eligibility; only order changes. Relative model scores are not calibrated probabilities. Small reused corpus, not held-out answer quality.");
        json.writerWithDefaultPrettyPrinter().writeValue(out.resolve("summary.json").toFile(),summary);
        System.out.println("RERANK_REPORT="+out);System.exit(gate?0:2);
    }
}
