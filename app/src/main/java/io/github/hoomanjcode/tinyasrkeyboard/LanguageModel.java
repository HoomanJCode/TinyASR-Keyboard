package io.github.hoomanjcode.tinyasrkeyboard;

enum LanguageModel {
    GEMMA("Gemma 3 270M IT · Q8_0","wave","Smaller model for short drafts and suggestions",
        "ggml-org/gemma-3-270m-it-GGUF","e7647be17ae1108f2f605ed061ca0608b171afff",
        "gemma-3-270m-it-Q8_0.gguf",291545600L,"0ef57d2c838458a1952664260dcba38e5bdda37494f3af732f06e4add24068e3",
        "https://huggingface.co/google/gemma-3-270m-it"),
    GEMMA_1B("Gemma 3 1B IT · Q4_K_M","compose","More capacity for writing. Uses more memory",
        "ggml-org/gemma-3-1b-it-GGUF","f9c28bcd85737ffc5aef028638d3341d49869c27",
        "gemma-3-1b-it-Q4_K_M.gguf",806058240L,"8ccc5cd1f1b3602548715ae25a66ed73fd5dc68a210412eea643eb20eb75a135",
        "https://huggingface.co/google/gemma-3-1b-it");

    static final String TERMS="https://gemma.ai/resources/terms/";
    static final String POLICY="https://gemma.ai/resources/prohibited_use_policy/";
    final String label,avatar,description,source,url,file,sha,card;
    final long bytes;
    LanguageModel(String label,String avatar,String description,String repo,String revision,
                  String file,long bytes,String sha,String card){
        this.label=label;this.avatar=avatar;this.description=description;this.file=file;
        this.bytes=bytes;this.sha=sha;this.card=card;
        source="https://huggingface.co/"+repo;
        url=source+"/resolve/"+revision+"/"+file;
    }
}
