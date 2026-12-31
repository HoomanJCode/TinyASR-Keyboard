package io.github.hoomanjcode.tinyasrkeyboard;

enum LanguageModel {
    QWEN("Qwen3 0.6B · Q4_K_M","unsloth/Qwen3-0.6B-GGUF","50968a4468ef4233ed78cd7c3de230dd1d61a56b",
        "Qwen3-0.6B-Q4_K_M.gguf",396705472L,"ac2d97712095a558e31573f62f466a3f9d93990898b0ec79d7c974c1780d524a",
        "https://huggingface.co/Qwen/Qwen3-0.6B","Apache 2.0","https://www.apache.org/licenses/LICENSE-2.0"),
    GEMMA("Gemma 3 270M IT · Q8_0","ggml-org/gemma-3-270m-it-GGUF","e7647be17ae1108f2f605ed061ca0608b171afff",
        "gemma-3-270m-it-Q8_0.gguf",291545600L,"0ef57d2c838458a1952664260dcba38e5bdda37494f3af732f06e4add24068e3",
        "https://huggingface.co/google/gemma-3-270m-it","Gemma Terms of Use","https://gemma.ai/resources/terms/");

    final String label,source,url,file,sha,card,license,terms;
    final long bytes;
    LanguageModel(String label,String repo,String revision,String file,long bytes,String sha,
                  String card,String license,String terms){
        this.label=label;this.file=file;this.bytes=bytes;this.sha=sha;
        this.card=card;this.license=license;this.terms=terms;
        source="https://huggingface.co/"+repo;
        url=source+"/resolve/"+revision+"/"+file;
    }
}
