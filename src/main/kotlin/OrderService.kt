package com.example.service

import com.example.dto.CreateOrderRequest
import com.example.dto.OrderItemResponse
import com.example.dto.OrderResponse
import com.example.model.Order
import com.example.model.OrderItem
import com.example.repository.OrderItemRepository
import com.example.repository.OrderRepository
import com.example.repository.ProductRepository
import java.math.BigDecimal
import java.time.Instant

class OrderService(
    private val orderRepository: OrderRepository,
    private val orderItemRepository: OrderItemRepository,
    private val productRepository: ProductRepository
) {

    fun createOrder(userId: Long, request: CreateOrderRequest): OrderResponse {
        val orderItems = mutableListOf<OrderItemResponse>()
        var totalAmount = BigDecimal.ZERO

        request.items.forEach { item ->
            val product = productRepository.findById(item.productId)
                ?: throw IllegalArgumentException("Product with id ${item.productId} not found")

            if (product.stock < item.quantity) {
                throw IllegalArgumentException("Insufficient stock for product ${product.name}. Available: ${product.stock}, requested: ${item.quantity}")
            }

            val price = product.price
            val subtotal = price.multiply(BigDecimal(item.quantity))
            totalAmount = totalAmount.add(subtotal)

            orderItems.add(
                OrderItemResponse(
                    productId = product.id!!,
                    productName = product.name,
                    quantity = item.quantity,
                    price = price.toDouble(),
                    subtotal = subtotal.toDouble()
                )
            )
        }

        val order = Order(
            userId = userId,
            status = "PENDING",  // Строка вместо enum
            totalAmount = totalAmount,
            createdAt = Instant.now(),
            updatedAt = Instant.now()
        )

        val savedOrder = orderRepository.create(order)

        request.items.forEach { item ->
            val product = productRepository.findById(item.productId)!!
            productRepository.decreaseStock(item.productId, item.quantity)

            val orderItem = OrderItem(
                orderId = savedOrder.id!!,
                productId = item.productId,
                quantity = item.quantity,
                price = product.price,
                createdAt = Instant.now()
            )
            orderItemRepository.create(orderItem)
        }

        return OrderResponse.fromOrder(savedOrder, orderItems)
    }

    fun getUserOrders(userId: Long): List<OrderResponse> {
        val orders = orderRepository.findByUserId(userId)
        return orders.map { order ->
            val items = orderItemRepository.findByOrderId(order.id!!)
            val itemResponses = items.map { item ->
                val product = productRepository.findById(item.productId)!!
                OrderItemResponse(
                    productId = item.productId,
                    productName = product.name,
                    quantity = item.quantity,
                    price = item.price.toDouble(),
                    subtotal = item.subtotal.toDouble()
                )
            }
            OrderResponse(
                id = order.id!!,
                status = order.status,  // Уже строка
                totalAmount = order.totalAmount.toDouble(),
                items = itemResponses,
                createdAt = order.createdAt.toString()
            )
        }
    }

    fun cancelOrder(orderId: Long, userId: Long): Boolean {
        val order = orderRepository.findById(orderId)
            ?: throw IllegalArgumentException("Order not found")

        if (order.userId != userId) {
            throw IllegalArgumentException("You can only cancel your own orders")
        }

        if (order.status != "PENDING") {  // Строка вместо enum
            throw IllegalArgumentException("Only pending orders can be cancelled")
        }

        val items = orderItemRepository.findByOrderId(orderId)
        items.forEach { item ->
            productRepository.decreaseStock(item.productId, -item.quantity)
        }

        return orderRepository.updateStatus(orderId, "CANCELLED")  // Строка вместо enum
    }
}