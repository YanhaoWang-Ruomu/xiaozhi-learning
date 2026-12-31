package com.ruomu.enterprisesupport.service;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.ruomu.enterprisesupport.config.*;import com.ruomu.enterprisesupport.dto.KnowledgeSearchResponse.Match;
import org.springframework.core.env.StandardEnvironment;
import java.nio.file.*;import java.nio.charset.StandardCharsets;import java.time.Instant;import java.util.*;import java.util.concurrent.atomic.AtomicInteger;
public final class EvidenceChallengeEval {
    public record Case(String id,String query,List<Match> first,List<Match> second,String status,List<Integer> required){}
    public static List<Case> load(Path path) throws Exception {
        var cases = List.of(new ObjectMapper().readValue(path.toFile(), Case[].class));
        if (cases.isEmpty()) throw new IllegalArgumentException("Empty challenge");
        var ids = new HashSet<String>();
        for (Case c : cases) {
            if (!ids.add(c.id()) || c.query().isBlank() || c.query().length() > 500
                    || !Set.of("FOUND", "CORRECTED", "INSUFFICIENT", "CONFLICT").contains(c.status())) {
                throw new IllegalArgumentException("Invalid challenge " + c.id());
            }
            for (var hits : List.of(c.first(), c.second())) {
                if (hits.size() > 2 || hits.stream().map(Match::index).distinct().count() != hits.size()
                        || hits.stream().anyMatch(m -> m.source().isBlank() || m.text().isBlank()
                            || m.text().length() > 4000 || !Double.isFinite(m.score()))) {
                    throw new IllegalArgumentException("Invalid evidence " + c.id());
                }
            }
            var pool = "CORRECTED".equals(c.status()) ? c.second() : c.first();
            boolean needsEvidence = Set.of("FOUND", "CORRECTED").contains(c.status());
            if (needsEvidence == c.required().isEmpty() || Set.copyOf(c.required()).size() != c.required().size()
                    || !pool.stream().map(Match::index).toList().containsAll(c.required())
                    || ("CONFLICT".equals(c.status()) && pool.size() != 2)) {
                throw new IllegalArgumentException("Invalid expected evidence " + c.id());
            }
        }
        return cases;
    }

    public static void main(String[] args)throws Exception{
        if (args.length != 2) throw new IllegalArgumentException("dataset output");
        var json=new ObjectMapper();Path dataset=Path.of(args[0]),out=Path.of(args[1]);Files.createDirectory(out);
        var cases=load(dataset);
        DashScopeNetworkConfig.dashScopeNetworkPolicy(new StandardEnvironment()).postProcessBeanFactory(null);
        var model=new AiConfig().qwenChatModel();var rows=new ArrayList<Map<String,Object>>();
        for(var c:cases){
            var calls=new AtomicInteger();var raw=new ArrayList<String>();var providerFailed=new java.util.concurrent.atomic.AtomicBoolean();
            var service=new CorrectiveKnowledgeService(q->calls.getAndIncrement()==0?c.first():c.second(),p->{try{String answer=model.chat(p);raw.add(answer);return answer;}catch(RuntimeException e){providerFailed.set(true);throw e;}});
            service.setExtractive(true);var r=service.search(c.query());
            var cited = r.accepted().stream().map(Match::index).collect(java.util.stream.Collectors.toSet());
            boolean passed=c.status().equals(r.status()) && cited.equals(Set.copyOf(c.required())) && r.attempts().size()<=2;
            var row=new LinkedHashMap<String,Object>();row.put("case",c);row.put("actual",r);row.put("rawJudgments",raw);row.put("passed",passed);rows.add(row);
            Files.writeString(out.resolve("trials.jsonl"),json.writeValueAsString(row)+"\n",StandardCharsets.UTF_8,StandardOpenOption.CREATE,StandardOpenOption.APPEND);
            System.out.println(c.id()+" "+r.status()+" "+passed);
            if(providerFailed.get())break;
        }
        long passed=rows.stream().filter(r->Boolean.TRUE.equals(r.get("passed"))).count();
        json.writerWithDefaultPrettyPrinter().writeValue(out.resolve("summary.json").toFile(),Map.of("at",Instant.now().toString(),"planned",cases.size(),"recorded",rows.size(),"passed",passed,
            "datasetSha256",java.util.HexFormat.of().formatHex(java.security.MessageDigest.getInstance("SHA-256").digest(Files.readAllBytes(dataset))),
            "mode","LIVE_QWEN_SYNTHETIC_CONTROLLED_EVIDENCE","limits","New fictional evidence; no Pinecone or business databases. Fixed reference labels; review borderline capability questions separately. Extractive quotes establish provenance, not truth or instruction safety."));
        System.exit(passed==cases.size()?0:2);
    }
}
