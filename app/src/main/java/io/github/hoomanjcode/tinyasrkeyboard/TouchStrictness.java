package io.github.hoomanjcode.tinyasrkeyboard;

/** Controls evidence from actual key hit regions. Word autocorrection has separate thresholds. */
enum TouchStrictness {
    LOW("Low","Correct more often across the tapped key, including strong short-word matches.",2,.18f,.20f,405,32),
    BALANCED("Balanced","Use nearby keys at word boundaries and strong shared-edge taps.",4,.14f,.17f,425,36),
    HIGH("High","Require a tap close to a shared key edge and a stronger dictionary match.",4,.09f,.12f,465,60);

    final String label,description;
    final int minimumLength,frequency,lead;
    final float edge,distance;

    TouchStrictness(String label,String description,int minimumLength,float edge,float distance,int frequency,int lead){
        this.label=label;this.description=description;this.minimumLength=minimumLength;
        this.edge=edge;this.distance=distance;this.frequency=frequency;this.lead=lead;
    }

    static TouchStrictness from(int value){
        if(value==LOW.ordinal())return LOW;
        if(value==HIGH.ordinal())return HIGH;
        return BALANCED;
    }
    int frequency(int length){
        return length==2?560:length==3?505:frequency;
    }
    int lead(int length){
        return length==2?125:length==3?80:lead;
    }
}
