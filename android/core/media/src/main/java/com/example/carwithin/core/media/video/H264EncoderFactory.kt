package com.example.carwithin.core.media.video

import com.example.carwithin.core.session.port.EncoderConfig
import com.example.carwithin.core.session.port.EncoderFactory
import com.example.carwithin.core.session.port.EncoderListener
import com.example.carwithin.core.session.port.EncoderPort

class H264EncoderFactory : EncoderFactory {
    override fun create(config: EncoderConfig, listener: EncoderListener): EncoderPort =
        H264EncoderPipeline(config, listener)
}
