package br.com.controlegastos.investments.web;

import br.com.controlegastos.investments.application.PortfolioEvolutionService;
import br.com.controlegastos.investments.domain.PortfolioSnapshot;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/investments/evolution")
class EvolutionController {

    private final PortfolioEvolutionService service;

    EvolutionController(PortfolioEvolutionService service) {
        this.service = service;
    }

    @GetMapping
    List<EvolutionMonthResponse> history() {
        return service.history().stream().map(EvolutionMonthResponse::from).toList();
    }

    record EvolutionMonthResponse(String month, boolean complete, EvolutionBucketResponse fixedIncome,
                                  EvolutionBucketResponse treasury, EvolutionBucketResponse savings,
                                  EvolutionBucketResponse stocks, EvolutionBucketResponse fiis,
                                  EvolutionBucketResponse fiagros) {

        static EvolutionMonthResponse from(PortfolioSnapshot s) {
            return new EvolutionMonthResponse(s.month().toString(), s.complete(),
                    EvolutionBucketResponse.from(s.fixedIncome()), EvolutionBucketResponse.from(s.treasury()),
                    EvolutionBucketResponse.from(s.savings()), EvolutionBucketResponse.from(s.stocks()),
                    EvolutionBucketResponse.from(s.fiis()), EvolutionBucketResponse.from(s.fiagros()));
        }
    }

    record EvolutionBucketResponse(MoneyJson.Dto cost, MoneyJson.Dto current) {

        static EvolutionBucketResponse from(PortfolioSnapshot.Bucket bucket) {
            return new EvolutionBucketResponse(MoneyJson.Dto.of(bucket.cost()), MoneyJson.Dto.of(bucket.current()));
        }
    }
}
